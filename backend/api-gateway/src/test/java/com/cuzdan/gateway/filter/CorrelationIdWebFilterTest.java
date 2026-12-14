package com.cuzdan.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.web.CorrelationIds;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;

/**
 * Gateway her istek için kendi correlation id'sini üretir (plan §9.4): istemcinin gönderdiği değer
 * loglara taşınmasın diye ezilir; aynı id servise giden istekte, yanıt başlığında ve hata gövdesinde olur.
 */
class CorrelationIdWebFilterTest {

    private final CorrelationIdWebFilter filter = new CorrelationIdWebFilter();

    private ServerWebExchange run(MockServerWebExchange exchange, AtomicReference<ServerWebExchange> seen) {
        filter.filter(exchange, forwarded -> {
            seen.set(forwarded);
            return forwarded.getResponse().setComplete();
        }).block();
        return seen.get();
    }

    @Test
    void generatesId_andPutsItOnRequestResponseAndAttribute() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/x").build());
        AtomicReference<ServerWebExchange> seen = new AtomicReference<>();

        ServerWebExchange forwarded = run(exchange, seen);

        String id = forwarded.getRequest().getHeaders().getFirst(CorrelationIds.HEADER);
        assertThat(id).isNotBlank();
        assertThat((String) exchange.getAttribute(GatewayAttributes.CORRELATION_ID)).isEqualTo(id);
        assertThat(exchange.getResponse().getHeaders().get(CorrelationIds.HEADER)).containsExactly(id);
    }

    @Test
    void clientSuppliedId_isOverwritten() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/x")
                .header(CorrelationIds.HEADER, "attacker-chosen-id").build());
        AtomicReference<ServerWebExchange> seen = new AtomicReference<>();

        ServerWebExchange forwarded = run(exchange, seen);

        assertThat(forwarded.getRequest().getHeaders().get(CorrelationIds.HEADER))
                .hasSize(1).doesNotContain("attacker-chosen-id");
    }

    @Test
    void eachRequestGetsADifferentId() {
        AtomicReference<ServerWebExchange> a = new AtomicReference<>();
        AtomicReference<ServerWebExchange> b = new AtomicReference<>();
        run(MockServerWebExchange.from(MockServerHttpRequest.get("/a").build()), a);
        run(MockServerWebExchange.from(MockServerHttpRequest.get("/b").build()), b);

        assertThat(a.get().getRequest().getHeaders().getFirst(CorrelationIds.HEADER))
                .isNotEqualTo(b.get().getRequest().getHeaders().getFirst(CorrelationIds.HEADER));
    }

    @Test
    void serviceHeaderOnResponse_doesNotDuplicate() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/x").build());

        filter.filter(exchange, forwarded -> {
            // Servis de aynı başlığı yanıta eklemiş olsun
            forwarded.getResponse().getHeaders().add(CorrelationIds.HEADER, "from-service");
            return forwarded.getResponse().setComplete();
        }).block();

        assertThat(exchange.getResponse().getHeaders().get(CorrelationIds.HEADER)).hasSize(1)
                .containsExactly((String) exchange.getAttribute(GatewayAttributes.CORRELATION_ID));
    }
}
