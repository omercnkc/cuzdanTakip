package com.cuzdan.gateway.ratelimit;

import java.net.InetSocketAddress;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.support.ipresolver.RemoteAddressResolver;
import org.springframework.cloud.gateway.support.ipresolver.XForwardedRemoteAddressResolver;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;

/**
 * Rate limit için istemcinin IP adresi (Faz 8.1).
 * <p>
 * Gateway doğrudan tarayıcıdan istek alıyorsa (yerel geliştirme) bağlantının adresi kullanılır;
 * X-Forwarded-For okunmaz, çünkü istemci bu başlığı istediği gibi yazıp sınırı atlatabilirdi.
 * <p>
 * Docker'da gateway nginx'in arkasındadır: bağlantı adresi her istekte nginx'in adresidir ve IP kovaları
 * (login: dakikada 10) TÜM kullanıcılar için tek kova olurdu. {@code cuzdan.gateway.trusted-proxies} önündeki
 * güvenilen proxy sayısıdır; 1 ise X-Forwarded-For'un SON değeri (nginx'in kendi eklediği gerçek istemci adresi)
 * alınır. İstemcinin başa yazdığı sahte değerler bu yüzden etkisizdir. Bu ayar ancak gateway'e yalnızca proxy
 * üzerinden ulaşılabiliyorsa güvenlidir (compose'da gateway portu dışarı açılmaz).
 */
@Component
public class ClientIpResolver {

    private final RemoteAddressResolver resolver;

    public ClientIpResolver(@Value("${cuzdan.gateway.trusted-proxies:0}") int trustedProxies) {
        if (trustedProxies < 0) {
            throw new IllegalArgumentException("cuzdan.gateway.trusted-proxies negatif olamaz: " + trustedProxies);
        }
        this.resolver = trustedProxies == 0
                ? new RemoteAddressResolver() { } // varsayılan: bağlantının adresi
                : XForwardedRemoteAddressResolver.maxTrustedIndex(trustedProxies);
    }

    public String resolve(ServerWebExchange exchange) {
        InetSocketAddress remote = resolver.resolve(exchange);
        if (remote == null) {
            return "unknown";
        }
        // X-Forwarded-For'dan gelen adres çözümlenmemiş (unresolved) olabilir: metni olduğu gibi kullan
        return remote.getAddress() != null ? remote.getAddress().getHostAddress() : remote.getHostString();
    }
}
