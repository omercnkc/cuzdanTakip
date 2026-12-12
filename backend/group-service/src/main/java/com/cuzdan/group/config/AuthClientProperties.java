package com.cuzdan.group.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * auth-service çağrılarının dayanıklılık ayarları (cuzdan.clients.auth.*). Zaman aşımı Feign'in kendi ayarındadır
 * (spring.cloud.openfeign.client.config.auth-service.read-timeout).
 *
 * @param failureRateThreshold    son çağrıların yüzde kaçı hatalıysa devre açılır
 * @param slidingWindowSize       hata oranının hesaplandığı son çağrı sayısı
 * @param minimumNumberOfCalls    bu kadar çağrı olmadan oran hesaplanmaz (ilk hata devreyi açmasın)
 * @param waitInOpenState         devre açıkken auth-service'e hiç gidilmeyen süre
 * @param permittedCallsInHalfOpen yarı açık durumda deneme amaçlı geçirilen çağrı sayısı
 * @param retryMaxAttempts        ilk deneme dahil toplam deneme (plan: 2)
 * @param retryWait               iki deneme arası bekleme
 * @param cacheTtl                group:user-info:{id} anahtarlarının ömrü (plan §10: 1 saat)
 */
@ConfigurationProperties(prefix = "cuzdan.clients.auth")
public record AuthClientProperties(
        @DefaultValue("50") float failureRateThreshold,
        @DefaultValue("10") int slidingWindowSize,
        @DefaultValue("5") int minimumNumberOfCalls,
        @DefaultValue("30s") Duration waitInOpenState,
        @DefaultValue("3") int permittedCallsInHalfOpen,
        @DefaultValue("2") int retryMaxAttempts,
        @DefaultValue("300ms") Duration retryWait,
        @DefaultValue("1h") Duration cacheTtl) {
}
