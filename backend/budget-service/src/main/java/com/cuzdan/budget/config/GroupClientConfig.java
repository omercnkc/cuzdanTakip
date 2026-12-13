package com.cuzdan.budget.config;

import com.cuzdan.budget.client.GroupBalanceClient;
import com.cuzdan.common.exception.BaseException;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * group-service istemcisi ve Resilience4j nesneleri (group-service'teki AuthClientConfig ile aynı desen). Devre
 * kesici ve yeniden deneme kodla kurulur: davranış tek dosyada görünür ve birim testinde aynı nesneler küçük
 * sürelerle yeniden kurulabilir.
 */
@Configuration
@EnableFeignClients(clients = GroupBalanceClient.class)
@EnableConfigurationProperties(GroupClientProperties.class)
public class GroupClientConfig {

    public static final String GROUP_SERVICE = "group-service";
    private static final Logger log = LoggerFactory.getLogger(GroupClientConfig.class);

    @Bean
    public CircuitBreaker groupServiceCircuitBreaker(GroupClientProperties props) {
        return circuitBreaker(props);
    }

    @Bean
    public Retry groupServiceRetry(GroupClientProperties props) {
        return retry(props);
    }

    /**
     * Geçici (altyapı) hatası mı? Zaman aşımı / bağlantı hatası (Feign RetryableException) ve 5xx. 4xx yeniden
     * denenmez ve devreye hata yazılmaz: group-service ayaktadır, aynı istek yine aynı yanıtı alır.
     */
    public static boolean isTransient(Throwable error) {
        if (error instanceof RetryableException) {
            return true;
        }
        return error instanceof BaseException base && base.getHttpStatus().is5xxServerError();
    }

    static CircuitBreaker circuitBreaker(GroupClientProperties props) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(props.slidingWindowSize())
                .minimumNumberOfCalls(props.minimumNumberOfCalls())
                .failureRateThreshold(props.failureRateThreshold())
                .waitDurationInOpenState(props.waitInOpenState())
                .permittedNumberOfCallsInHalfOpenState(props.permittedCallsInHalfOpen())
                .automaticTransitionFromOpenToHalfOpenEnabled(false)
                .recordException(GroupClientConfig::isTransient)
                .build();
        CircuitBreaker breaker = CircuitBreaker.of(GROUP_SERVICE, config);
        breaker.getEventPublisher().onStateTransition(event ->
                log.warn("group-service devre kesici: {}", event.getStateTransition()));
        return breaker;
    }

    static Retry retry(GroupClientProperties props) {
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(props.retryMaxAttempts())
                .waitDuration(props.retryWait())
                // Devre açıkken (CallNotPermittedException) tekrar denemek anlamsız: predicate false döner
                .retryOnException(GroupClientConfig::isTransient)
                .build();
        return Retry.of(GROUP_SERVICE, config);
    }
}
