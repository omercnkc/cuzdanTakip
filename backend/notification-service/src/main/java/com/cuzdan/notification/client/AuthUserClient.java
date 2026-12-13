package com.cuzdan.notification.client;

import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * auth-service'in servisler arası kullanıcı uçları (plan §5.1). "auth-service" adı Eureka'dan gerçek adrese çözülür.
 * Ortak ayarlar common-lib'den gelir: X-Internal-Api-Key ve X-Correlation-Id başlıkları, karşı tarafın
 * ErrorResponse'unu istisnaya çeviren hata çözücü. Zaman aşımı application.yml'de
 * (spring.cloud.openfeign.client.config.auth-service).
 * <p>
 * Devre kesici ve Feign tarafında yeniden deneme yok: çağrı bir olay tüketicisinin içinden yapılır, hata olursa
 * mesajın kendisi yeniden denenir (3 deneme), yine olmazsa notification.dlq'ya düşer (plan §5.1 S5).
 */
@FeignClient(name = "auth-service", path = "/internal/users")
public interface AuthUserClient {

    /** S5: durumu ACTIVE olan bütün kullanıcıların id'leri. */
    @GetMapping("/active-ids")
    List<Long> findActiveIds();
}
