package com.cuzdan.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.auth.config.GroupClientConfig;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.service.GroupBalanceService;
import com.cuzdan.auth.support.FakeGroupService;
import com.cuzdan.common.autoconfigure.CommonFeignAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonJwtAutoConfiguration;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import com.cuzdan.common.web.CorrelationIds;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Gerçek Feign istemcisi (HTTP) ve sahte group-service ile S8: başlıklar, JSON çözümü, hata çözücü ve zaman aşımı.
 * auth-service'in entegrasyon testlerinde DB yok; bu yüzden tüm uygulama değil, yalnızca Feign'in ihtiyaç
 * duyduğu auto-configuration'lar ve istemci/servis sınıfları açılır (DB, Redis, Eureka, güvenlik zinciri yok).
 */
@SpringBootTest(classes = {GroupClientConfig.class, GroupBalanceService.class}, properties = {
        "cuzdan.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long-for-hs256!",
        "cuzdan.security.internal-api-key=test-internal-key",
        "spring.cloud.openfeign.client.config.group-service.read-timeout=500"
})
@ImportAutoConfiguration({JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
        FeignAutoConfiguration.class, CommonJwtAutoConfiguration.class, CommonFeignAutoConfiguration.class})
class GroupBalanceClientIntegrationTest {

    private static final FakeGroupService groupService = FakeGroupService.instance();

    @Autowired
    private GroupBalanceService groupBalances;
    @Autowired
    private CircuitBreaker groupServiceCircuitBreaker;

    @DynamicPropertySource
    static void groupServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.group-service.url", groupService::baseUrl);
    }

    @AfterEach
    void reset() {
        groupService.reset();
        groupServiceCircuitBreaker.reset();
    }

    @Test
    void sifirBakiye_istekInternalAnahtarVeCorrelationIdTasir() {
        MDC.put(CorrelationIds.MDC_KEY, "s8-correlation-1");
        try {
            assertThatCode(() -> groupBalances.requireSettled(5L)).doesNotThrowAnyException();
        } finally {
            MDC.remove(CorrelationIds.MDC_KEY);
        }

        assertThat(groupService.hits()).isEqualTo(1);
        assertThat(groupService.lastHeaders())
                .containsEntry("x-internal-api-key", "test-internal-key")
                .containsEntry("x-correlation-id", "s8-correlation-1");
    }

    @Test
    void jsonCozulur_borcVarsa422() {
        groupService.summary(5L, "12.50", "0.00", 2);

        assertThatThrownBy(() -> groupBalances.requireSettled(5L))
                .satisfies(ex -> assertThat(((BaseException) ex).getErrorCode())
                        .isEqualTo(AuthErrorCode.GROUP_BALANCE_NOT_ZERO));
    }

    @Test
    void groupService503Donerse_ikiDenemeSonra503() {
        groupService.failWith(503);

        assertThatThrownBy(() -> groupBalances.requireSettled(5L)).isInstanceOf(ServiceUnavailableException.class);
        assertThat(groupService.hits()).isEqualTo(2);
    }

    @Test
    void groupService401Donerse_yenidenDenenmez_kullaniciya503() {
        // group-service'in gerçek yanıtı: standart ErrorResponse (gövdesiz hata FeignErrorDecoder'da 503 sayılır)
        groupService.failWith(401, """
                {"status":401,"code":"INTERNAL_API_KEY_INVALID","message":"Geçersiz servis anahtarı"}""");

        assertThatThrownBy(() -> groupBalances.requireSettled(5L)).isInstanceOf(ServiceUnavailableException.class);
        assertThat(groupService.hits()).isEqualTo(1);
    }

    @Test
    void zamanAsimindaIkiDenemedenSonra503() {
        // read-timeout testte 500 ms: iki deneme ~1 sn sürer. Sunucu 5 sn bekletir; geniş pay, yük altında
        // (JaCoCo, paralel konteynerler) yavaşlayan makinede de "yavaş servisi sonuna kadar beklemedik"i ölçer.
        groupService.delay(Duration.ofSeconds(5));

        long start = System.nanoTime();
        assertThatThrownBy(() -> groupBalances.requireSettled(5L)).isInstanceOf(ServiceUnavailableException.class);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(groupService.hits()).isEqualTo(2);
        assertThat(elapsedMs).isLessThan(3000);
    }
}
