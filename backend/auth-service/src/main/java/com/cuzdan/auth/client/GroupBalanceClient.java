package com.cuzdan.auth.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * group-service'in servisler arası bakiye ucu (plan §5.1 S8). Feign bu arayüzün uygulamasını çalışma anında
 * üretir; "group-service" adı Eureka'dan gerçek adrese çözülür.
 * <p>
 * Ortak ayarlar common-lib'den gelir: InternalFeignRequestInterceptor X-Internal-Api-Key ve X-Correlation-Id
 * başlıklarını ekler, FeignErrorDecoder karşı tarafın ErrorResponse'unu istisnaya çevirir. Zaman aşımı
 * application.yml'de (spring.cloud.openfeign.client.config.group-service). Bu arayüz doğrudan kullanılmaz;
 * devre kesici, yeniden deneme ve hata çevirisi {@link com.cuzdan.auth.service.GroupBalanceService}'te.
 */
@FeignClient(name = "group-service", path = "/internal/groups")
public interface GroupBalanceClient {

    /** S8: kullanıcının tüm aktif gruplarındaki borç/alacak toplamı; hiç grubu yoksa sıfırlar. */
    @GetMapping("/users/{userId}/balance-summary")
    GroupBalanceSummary balanceSummary(@PathVariable("userId") Long userId);
}
