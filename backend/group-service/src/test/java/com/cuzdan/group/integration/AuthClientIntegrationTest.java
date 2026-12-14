package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.common.exception.ServiceUnavailableException;
import com.cuzdan.common.web.CorrelationIds;
import com.cuzdan.group.client.AuthUserSummary;
import com.cuzdan.group.service.AuthUserService;
import com.cuzdan.group.support.AbstractIntegrationTest;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Gerçek Feign istemcisi (HTTP), gerçek Redis ve sahte auth-service ile: başlıklar, JSON çözümü, hata çözücü,
 * zaman aşımı, cache ve fallback'in uçtan uca davranışı.
 */
class AuthClientIntegrationTest extends AbstractIntegrationTest {

    private static final String SERVER_ERROR = """
            {"status":500,"code":"INTERNAL_ERROR","message":"Beklenmeyen bir hata oluştu"}""";

    @Autowired
    private AuthUserService authUsers;

    @Test
    void istekInternalAnahtarVeCorrelationIdTasir() {
        MDC.put(CorrelationIds.MDC_KEY, "test-correlation-1");
        try {
            authUsers.findByIds(List.of(5L));
        } finally {
            MDC.remove(CorrelationIds.MDC_KEY);
        }

        assertThat(authService.lastHeaders())
                .containsEntry("x-internal-api-key", "test-internal-key")
                .containsEntry("x-correlation-id", "test-correlation-1");
    }

    @Test
    void s2_ikinciCagriRedisten_gelir_ttlBirSaat() {
        Map<Long, AuthUserSummary> first = authUsers.findByIds(List.of(7L, 8L));
        Map<Long, AuthUserSummary> second = authUsers.findByIds(List.of(8L, 7L));

        assertThat(first.get(7L).fullName()).isEqualTo("Ad7 Soyad7");
        assertThat(second).containsOnlyKeys(8L, 7L);
        assertThat(authService.hits()).isEqualTo(1);
        assertThat(redis.getExpire("group:user-info:7")).isBetween(3500L, 3600L);
    }

    @Test
    void s1_kayitliKayitsizVeAuthHatasi() {
        assertThat(authUsers.findByEmail("kullanici3@example.com")).map(AuthUserSummary::id).contains(3L);
        assertThat(authUsers.findByEmail("yok@example.com")).isEmpty();

        authService.failWith(500, SERVER_ERROR);
        assertThat(authUsers.findByEmail("kullanici4@example.com")).isEmpty(); // fallback
        assertThat(authService.hits()).isEqualTo(2 + 2); // başarılı 1 + 404 1 + 500 için 2 deneme
    }

    @Test
    void zamanAsimindaIkiDenemedenSonra503() {
        authService.delay(Duration.ofSeconds(5)); // read-timeout testte 500 ms; geniş pay yük altında da kararlı

        long start = System.nanoTime();
        assertThatThrownBy(() -> authUsers.findByIds(List.of(1L))).isInstanceOf(ServiceUnavailableException.class);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(authService.hits()).isEqualTo(2);
        assertThat(elapsedMs).isLessThan(3000); // 2 × 500 ms + bekleme; sunucunun 5 sn'sini beklemez
    }

    @Test
    void authKapaliyken_cachedekiKullaniciGrupKurabilir_cachedeOlmayan503Alir() throws Exception {
        authUsers.findByIds(List.of(1L)); // 1 cache'e girdi
        authService.failWith(503, null);

        mvc.perform(post("/api/groups").header(HttpHeaders.AUTHORIZATION, bearer(1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ev\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/groups").header(HttpHeaders.AUTHORIZATION, bearer(2L))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ev\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM expense_groups", Integer.class)).isEqualTo(1);
    }

    @Test
    void authServicedeOlmayanKullaniciGrupKuramaz404() throws Exception {
        authService.unknown(6L);

        mvc.perform(post("/api/groups").header(HttpHeaders.AUTHORIZATION, bearer(6L))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ev\"}"))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM expense_groups", Integer.class)).isZero();
    }

    @Test
    void devreAcilincaAuthServiceeIstekGitmez() {
        authService.failWith(500, SERVER_ERROR);
        // 3 istek × 2 deneme = 6 deneme planı; ama 5. hatada (en az 5 çağrı, oran %100) devre açılır ve
        // 3. isteğin ikinci denemesi hiç gönderilmez
        for (long id = 1; id <= 3; id++) {
            long userId = id;
            assertThatThrownBy(() -> authUsers.findByIds(List.of(userId)))
                    .isInstanceOf(ServiceUnavailableException.class);
        }
        assertThat(authServiceCircuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        int hitsWhenOpened = authService.hits();

        authService.reset(); // auth-service düzeldi ama devre hâlâ açık (10 dk)
        assertThatThrownBy(() -> authUsers.findByIds(List.of(9L))).isInstanceOf(ServiceUnavailableException.class);
        assertThat(hitsWhenOpened).isEqualTo(5);
        assertThat(authService.hits()).isZero();
    }
}
