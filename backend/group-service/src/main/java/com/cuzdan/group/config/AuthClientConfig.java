package com.cuzdan.group.config;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.group.client.AuthUserClient;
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
 * auth-service istemcisi ve Resilience4j nesneleri. Devre kesici ve yeniden deneme anotasyonla değil kodla
 * kurulur: davranış tek dosyada görünür ve birim testinde aynı nesneler küçük sürelerle yeniden kurulabilir.
 */
@Configuration
@EnableFeignClients(clients = AuthUserClient.class)
@EnableConfigurationProperties(AuthClientProperties.class)
public class AuthClientConfig {

    public static final String AUTH_SERVICE = "auth-service";
    private static final Logger log = LoggerFactory.getLogger(AuthClientConfig.class);

    @Bean
    public CircuitBreaker authServiceCircuitBreaker(AuthClientProperties props) {
        return circuitBreaker(props);
    }

    @Bean
    public Retry authServiceRetry(AuthClientProperties props) {
        return retry(props);
    }

    /**
     * Geçici (altyapı) hatası mı? Zaman aşımı / bağlantı hatası (Feign RetryableException) ve 5xx. 4xx iş
     * hatalarıdır (ör. kullanıcı yok): auth-service sağlıklıdır, ne yeniden denenir ne devreye hata yazılır.
     */
    public static boolean isTransient(Throwable error) {
        if (error instanceof RetryableException) {
            return true;
        }
        return error instanceof BaseException base && base.getHttpStatus().is5xxServerError();
    }

    static CircuitBreaker circuitBreaker(AuthClientProperties props) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(props.slidingWindowSize())
                .minimumNumberOfCalls(props.minimumNumberOfCalls())
                .failureRateThreshold(props.failureRateThreshold())
                .waitDurationInOpenState(props.waitInOpenState())
                .permittedNumberOfCallsInHalfOpenState(props.permittedCallsInHalfOpen())
                .automaticTransitionFromOpenToHalfOpenEnabled(false)
                // Yalnızca geçici hatalar sayılır; 4xx başarılı çağrı gibi değerlendirilir
                .recordException(AuthClientConfig::isTransient)
                .build();
        CircuitBreaker breaker = CircuitBreaker.of(AUTH_SERVICE, config);
        breaker.getEventPublisher().onStateTransition(event ->
                log.warn("auth-service devre kesici: {}", event.getStateTransition()));
        return breaker;
    }

    static Retry retry(AuthClientProperties props) {
        RetryConfig config = RetryConfig.custom()
                .maxAttempts(props.retryMaxAttempts())
                .waitDuration(props.retryWait())
                // Devre açıkken (CallNotPermittedException) tekrar denemek anlamsız: predicate false döner
                .retryOnException(AuthClientConfig::isTransient)
                .build();
        return Retry.of(AUTH_SERVICE, config);
    }
}
