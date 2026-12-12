package com.cuzdan.group.client;

import java.util.List;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * auth-service'in servisler arası kullanıcı uçları (plan §5.1). Feign bu arayüzün uygulamasını çalışma anında
 * üretir: her metot bir HTTP isteğine dönüşür. "auth-service" adı Eureka'dan gerçek adrese çözülür.
 * <p>
 * Ortak ayarlar common-lib'den gelir: InternalFeignRequestInterceptor X-Internal-Api-Key ve X-Correlation-Id
 * başlıklarını ekler, FeignErrorDecoder karşı tarafın ErrorResponse'unu hata koduyla birlikte istisnaya çevirir.
 * Zaman aşımı application.yml'de (spring.cloud.openfeign.client.config.auth-service). Ayar anahtarı istemcinin
 * adıdır; contextId verilseydi ayarlar o adla aranır ve "auth-service" altındaki zaman aşımı sessizce uygulanmazdı.
 * Bu arayüz doğrudan
 * kullanılmaz; devre kesici, yeniden deneme ve cache {@link com.cuzdan.group.service.AuthUserService}'te.
 */
@FeignClient(name = "auth-service", path = "/internal/users")
public interface AuthUserClient {

    /** S1: kayıtlı değilse 404 RESOURCE_NOT_FOUND. */
    @GetMapping("/by-email")
    AuthUserSummary findByEmail(@RequestParam("email") String email);

    /** S2: istenen sırayla döner, bulunamayan id'ler atlanır; en fazla 100 id. */
    @GetMapping("/batch")
    List<AuthUserSummary> findByIds(@RequestParam("ids") List<Long> ids);
}
