package com.cuzdan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

class ClientIpResolverTest {

    /** Docker ağında nginx konteynerinin adresi: gateway'e gelen her bağlantı buradan. */
    private static final InetSocketAddress NGINX = new InetSocketAddress("172.18.0.9", 41000);

    private static MockServerWebExchange request(String... forwardedFor) {
        MockServerHttpRequest.BaseBuilder<?> builder = MockServerHttpRequest.get("/api/auth/login").remoteAddress(NGINX);
        if (forwardedFor.length > 0) {
            builder.header("X-Forwarded-For", String.join(", ", forwardedFor));
        }
        return MockServerWebExchange.from(builder);
    }

    @Test
    void varsayilan_baglantiAdresi_xForwardedForYokSayilir() {
        ClientIpResolver resolver = new ClientIpResolver(0);

        assertThat(resolver.resolve(request("203.0.113.7"))).isEqualTo("172.18.0.9");
    }

    @Test
    void birGuvenilenProxy_nginxinEkledigiSonDegerAlinir() {
        ClientIpResolver resolver = new ClientIpResolver(1);

        assertThat(resolver.resolve(request("203.0.113.7"))).isEqualTo("203.0.113.7");
    }

    @Test
    void istemcininYazdigiSahteDegerlerEtkisiz() {
        ClientIpResolver resolver = new ClientIpResolver(1);

        // İstemci "1.1.1.1" yazdı; nginx gerçek adresi ($remote_addr) sona ekledi
        assertThat(resolver.resolve(request("1.1.1.1", "203.0.113.7"))).isEqualTo("203.0.113.7");
    }

    @Test
    void baslikYoksaBaglantiAdresi() {
        assertThat(new ClientIpResolver(1).resolve(request())).isEqualTo("172.18.0.9");
    }

    @Test
    void negatifDegerReddedilir() {
        assertThatThrownBy(() -> new ClientIpResolver(-1)).isInstanceOf(IllegalArgumentException.class);
    }
}
