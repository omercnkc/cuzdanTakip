package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cuzdan.budget.client.GroupBalanceClient;
import com.cuzdan.budget.client.GroupBalanceSummary;
import com.cuzdan.budget.config.GroupClientConfigAccess;
import com.cuzdan.budget.config.GroupClientProperties;
import com.cuzdan.common.exception.RemoteServiceException;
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
 * S3 dayanıklılık mantığı (Feign sahte): yeniden deneme, devre kesici ve "her durumda null" fallback'i.
 * Devre kesici ve retry üretimdeki kurucularla, küçük sayılarla kurulur.
 */
@ExtendWith(MockitoExtension.class)
class GroupSummaryServiceTest {

    /** Pencere 4 çağrı, en az 4 çağrı, %50 hata → açılır; denemeler arası 1 ms. */
    private static final GroupClientProperties PROPS =
            new GroupClientProperties(50, 4, 4, Duration.ofMinutes(10), 1, 2, Duration.ofMillis(1));

    private static final GroupBalanceSummary SUMMARY =
            new GroupBalanceSummary(new BigDecimal("120.50"), new BigDecimal("40.00"), 2);

    @Mock
    private GroupBalanceClient client;

    private CircuitBreaker breaker;
    private GroupSummaryService service;

    @BeforeEach
    void setUp() {
        breaker = GroupClientConfigAccess.circuitBreaker(PROPS);
        service = new GroupSummaryService(client, breaker, GroupClientConfigAccess.retry(PROPS));
    }

    @Test
    void basariliCagriOzetiAynenDondurur() {
        given(client.balanceSummary(7L)).willReturn(SUMMARY);

        assertThat(service.find(7L)).isEqualTo(SUMMARY);
    }

    @Test
    void zamanAsimiBirKezYenidenDenenir() {
        given(client.balanceSummary(7L)).willThrow(timeout()).willReturn(SUMMARY);

        assertThat(service.find(7L)).isEqualTo(SUMMARY);
        verify(client, times(2)).balanceSummary(7L);
    }

    @Test
    void ikiDenemeDeGeciciHataylaBiterseNull() {
        given(client.balanceSummary(7L)).willThrow(serverError());

        assertThat(service.find(7L)).isNull();
        verify(client, times(2)).balanceSummary(7L);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isEqualTo(2);
    }

    @Test
    void dortYuzluHataYenidenDenenmezDevreyeYazilmazYineNull() {
        given(client.balanceSummary(7L)).willThrow(
                new RemoteServiceException("INTERNAL_API_KEY_INVALID", HttpStatus.UNAUTHORIZED, "Geçersiz anahtar"));

        assertThat(service.find(7L)).isNull();
        verify(client, times(1)).balanceSummary(7L);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    @Test
    void devreAcikkenGroupServiceeGidilmezNullDoner() {
        given(client.balanceSummary(anyLong())).willThrow(timeout());
        service.find(1L);
        service.find(2L); // 4 başarısız deneme → devre açık
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        assertThat(service.find(3L)).isNull();
        verify(client, never()).balanceSummary(3L);
    }

    /** Feign'in okuma zaman aşımında fırlattığı istisna. */
    private static RetryableException timeout() {
        Request request = Request.create(Request.HttpMethod.GET, "http://group-service/internal/groups", Map.of(),
                null, StandardCharsets.UTF_8, null);
        return new RetryableException(-1, "Read timed out", Request.HttpMethod.GET, (Long) null, request);
    }

    private static RemoteServiceException serverError() {
        return new RemoteServiceException("SERVICE_UNAVAILABLE", HttpStatus.SERVICE_UNAVAILABLE, "Servis kapalı");
    }
}
