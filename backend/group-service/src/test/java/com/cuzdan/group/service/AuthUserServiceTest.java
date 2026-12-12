package com.cuzdan.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cuzdan.common.exception.RemoteServiceException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import com.cuzdan.group.client.AuthUserClient;
import com.cuzdan.group.client.AuthUserSummary;
import com.cuzdan.group.config.AuthClientConfigAccess;
import com.cuzdan.group.config.AuthClientProperties;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/**
 * Dayanıklılık mantığı (Feign ve Redis sahte): yeniden deneme, devre kesici, fallback ve cache birleştirme.
 * Devre kesici ve retry üretimdeki kurucularla, küçük sayılarla kurulur.
 */
@ExtendWith(MockitoExtension.class)
class AuthUserServiceTest {

    /** Pencere 4 çağrı, en az 4 çağrı, %50 hata → açılır; denemeler arası 1 ms. */
    private static final AuthClientProperties PROPS = new AuthClientProperties(50, 4, 4, Duration.ofMinutes(10), 1,
            2, Duration.ofMillis(1), Duration.ofHours(1));

    @Mock
    private AuthUserClient client;
    @Mock
    private UserInfoCache cache;

    private CircuitBreaker breaker;
    private AuthUserService service;

    @BeforeEach
    void setUp() {
        breaker = AuthClientConfigAccess.circuitBreaker(PROPS);
        service = new AuthUserService(client, cache, breaker, AuthClientConfigAccess.retry(PROPS));
    }

    // ---------- S1 ----------

    @Test
    void s1_zamanAsimiBirKezYenidenDenenir() {
        given(client.findByEmail("a@x.com")).willThrow(timeout()).willReturn(user(1));

        assertThat(service.findByEmail("a@x.com")).contains(user(1));
        verify(client, times(2)).findByEmail("a@x.com");
        verify(cache).putAll(List.of(user(1)));
    }

    @Test
    void s1_kayitsizKullaniciBosDonerYenidenDenenmezDevreyeYazilmaz() {
        given(client.findByEmail(anyString())).willThrow(notFound());

        assertThat(service.findByEmail("yok@x.com")).isEmpty();
        verify(client, times(1)).findByEmail(anyString());
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void s1_authKapaliysaFallbackBos() {
        given(client.findByEmail(anyString())).willThrow(timeout());

        assertThat(service.findByEmail("a@x.com")).isEmpty();
        verify(client, times(2)).findByEmail(anyString());
    }

    // ---------- S2 ----------

    @Test
    void s2_hepsiCachedeyseAuthServiceeGidilmez() {
        given(cache.getAll(List.of(1L, 2L))).willReturn(Map.of(1L, user(1), 2L, user(2)));

        assertThat(service.findByIds(List.of(1L, 2L, 1L))).containsOnlyKeys(1L, 2L);
        verify(client, never()).findByIds(anyList());
    }

    @Test
    void s2_eksiklerGetirilirCacheeYazilirSiraKorunur() {
        given(cache.getAll(List.of(3L, 1L, 2L))).willReturn(Map.of(1L, user(1)));
        given(client.findByIds(List.of(3L, 2L))).willReturn(List.of(user(3), user(2)));

        assertThat(service.findByIds(List.of(3L, 1L, 2L)).keySet()).containsExactly(3L, 1L, 2L);
        verify(cache).putAll(List.of(user(3), user(2)));
    }

    @Test
    void s2_authServicedeOlmayanIdSonuctaYerAlmaz() {
        given(cache.getAll(List.of(1L, 9L))).willReturn(Map.of());
        given(client.findByIds(List.of(1L, 9L))).willReturn(List.of(user(1)));

        assertThat(service.findByIds(List.of(1L, 9L))).containsOnlyKeys(1L);
    }

    @Test
    void s2_yuzdenFazlaIdYuzerliGruplarlaIstenir() {
        List<Long> ids = LongStream.rangeClosed(1, 250).boxed().toList();
        given(cache.getAll(ids)).willReturn(Map.of());
        given(client.findByIds(anyList())).willAnswer(inv -> inv.<List<Long>>getArgument(0).stream()
                .map(AuthUserServiceTest::user).toList());

        assertThat(service.findByIds(ids)).hasSize(250);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> chunks = ArgumentCaptor.forClass(List.class);
        verify(client, times(3)).findByIds(chunks.capture());
        assertThat(chunks.getAllValues()).extracting(List::size).containsExactly(100, 100, 50);
    }

    @Test
    void s2_authKapaliVeCachedeYoksa503() {
        given(cache.getAll(List.of(1L))).willReturn(Map.of());
        given(client.findByIds(anyList())).willThrow(timeout());

        assertThatThrownBy(() -> service.findByIds(List.of(1L))).isInstanceOf(ServiceUnavailableException.class);
        verify(client, times(2)).findByIds(anyList());
    }

    @Test
    void s2_5xxHataGecicidirYenidenDenenir() {
        given(cache.getAll(List.of(1L))).willReturn(Map.of());
        given(client.findByIds(anyList()))
                .willThrow(new RemoteServiceException("INTERNAL_ERROR", HttpStatus.INTERNAL_SERVER_ERROR, "x"))
                .willReturn(List.of(user(1)));

        assertThat(service.findByIds(List.of(1L))).containsOnlyKeys(1L);
    }

    // ---------- devre kesici ----------

    @Test
    void ardArdaHatalardanSonraDevreAcilirVeAuthServiceeHicGidilmez() {
        given(cache.getAll(anyList())).willReturn(Map.of());
        given(client.findByIds(anyList())).willThrow(timeout());

        // 2 istek × 2 deneme = 4 başarısız çağrı → pencere doldu, oran %100 → OPEN
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> service.findByIds(List.of(1L))).isInstanceOf(ServiceUnavailableException.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // Açıkken: istek hiç gönderilmez, yeniden de denenmez, anında 503
        assertThatThrownBy(() -> service.findByIds(List.of(1L))).isInstanceOf(ServiceUnavailableException.class);
        assertThat(service.findByEmail("a@x.com")).isEmpty();
        verify(client, times(4)).findByIds(anyList());
        verify(client, never()).findByEmail(anyString());
    }

    @Test
    void isHatalariDevreyiAcmaz() {
        given(client.findByEmail(anyString())).willThrow(notFound());

        for (int i = 0; i < 10; i++) {
            service.findByEmail("yok@x.com");
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    // ---------- yardımcılar ----------

    private static AuthUserSummary user(long id) {
        return new AuthUserSummary(id, "Ad" + id, "Soyad" + id, "kullanici" + id + "@example.com", "ACTIVE");
    }

    /** Feign'in okuma zaman aşımında fırlattığı istisna. */
    private static RetryableException timeout() {
        Request request = Request.create(Request.HttpMethod.GET, "http://auth-service/internal/users", Map.of(),
                null, StandardCharsets.UTF_8, null);
        return new RetryableException(-1, "Read timed out", Request.HttpMethod.GET, (Long) null, request);
    }

    private static RemoteServiceException notFound() {
        return new RemoteServiceException("RESOURCE_NOT_FOUND", HttpStatus.NOT_FOUND, "Kullanıcı bulunamadı");
    }
}
