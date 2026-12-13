package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cuzdan.auth.client.GroupBalanceClient;
import com.cuzdan.auth.client.GroupBalanceSummary;
import com.cuzdan.auth.config.GroupClientConfigAccess;
import com.cuzdan.auth.config.GroupClientProperties;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.RemoteServiceException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

/**
 * S8 kararı ve dayanıklılık (Feign sahte): sıfır bakiye geçer, borç/alacak 422, doğrulanamayan her durum 503.
 * Devre kesici ve retry üretimdeki kurucularla, küçük sayılarla kurulur.
 */
@ExtendWith(MockitoExtension.class)
class GroupBalanceServiceTest {

    /** Pencere 4 çağrı, en az 4 çağrı, %50 hata → açılır; denemeler arası 1 ms. */
    private static final GroupClientProperties PROPS =
            new GroupClientProperties(50, 4, 4, Duration.ofMinutes(10), 1, 2, Duration.ofMillis(1));

    @Mock
    private GroupBalanceClient client;

    private CircuitBreaker breaker;
    private GroupBalanceService service;

    @BeforeEach
    void setUp() {
        breaker = GroupClientConfigAccess.circuitBreaker(PROPS);
        service = new GroupBalanceService(client, breaker, GroupClientConfigAccess.retry(PROPS));
    }

    @Test
    void sifirBakiyeGecer_olcekFarkiOnemsiz() {
        given(client.balanceSummary(7L)).willReturn(summary("0.00", "0", 3));

        assertThatCode(() -> service.requireSettled(7L)).doesNotThrowAnyException();
    }

    @Test
    void borcVarsa422() {
        given(client.balanceSummary(7L)).willReturn(summary("0.01", "0.00", 1));

        assertThatThrownBy(() -> service.requireSettled(7L))
                .satisfies(ex -> assertThat(((BaseException) ex).getErrorCode())
                        .isEqualTo(AuthErrorCode.GROUP_BALANCE_NOT_ZERO));
    }

    @Test
    void alacakVarsaDa422() {
        given(client.balanceSummary(7L)).willReturn(summary("0.00", "25.00", 1));

        assertThatThrownBy(() -> service.requireSettled(7L))
                .satisfies(ex -> assertThat(((BaseException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));
    }

    @Test
    void zamanAsimiBirKezYenidenDenenir() {
        given(client.balanceSummary(7L)).willThrow(timeout()).willReturn(summary("0", "0", 0));

        assertThatCode(() -> service.requireSettled(7L)).doesNotThrowAnyException();
        verify(client, times(2)).balanceSummary(7L);
    }

    @Test
    void groupServiceKapaliysa503_ikiDeneme() {
        given(client.balanceSummary(7L)).willThrow(
                new RemoteServiceException("SERVICE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, "kapalı"));

        assertThatThrownBy(() -> service.requireSettled(7L)).isInstanceOf(ServiceUnavailableException.class)
                .satisfies(ex -> assertThat(((BaseException) ex).getErrorCode())
                        .isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE));
        verify(client, times(2)).balanceSummary(7L);
    }

    @Test
    void dortYuzluHataKullaniciyaSizmaz503_yenidenDenenmez() {
        given(client.balanceSummary(7L)).willThrow(
                new RemoteServiceException("INTERNAL_API_KEY_INVALID", HttpStatus.UNAUTHORIZED, "Geçersiz anahtar"));

        assertThatThrownBy(() -> service.requireSettled(7L)).isInstanceOf(ServiceUnavailableException.class);
        verify(client, times(1)).balanceSummary(7L);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void devreAcikkenIstekGitmez503() {
        given(client.balanceSummary(anyLong())).willThrow(timeout());
        for (long id = 1; id <= 2; id++) {
            long userId = id;
            assertThatThrownBy(() -> service.requireSettled(userId)).isInstanceOf(ServiceUnavailableException.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertThatThrownBy(() -> service.requireSettled(3L)).isInstanceOf(ServiceUnavailableException.class);
        verify(client, never()).balanceSummary(3L);
    }

    private static GroupBalanceSummary summary(String owed, String receivable, int groups) {
        return new GroupBalanceSummary(new BigDecimal(owed), new BigDecimal(receivable), groups);
    }

    /** Feign'in okuma zaman aşımında fırlattığı istisna. */
    private static RetryableException timeout() {
        Request request = Request.create(Request.HttpMethod.GET, "http://group-service/internal/groups", Map.of(),
                null, StandardCharsets.UTF_8, null);
        return new RetryableException(-1, "Read timed out", Request.HttpMethod.GET, (Long) null, request);
    }
}
