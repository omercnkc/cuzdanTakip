package com.cuzdan.gateway.filter;

import com.cuzdan.common.web.CorrelationIds;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Her istek için yeni bir correlation id üretir (plan §9.4: gateway üretir).
 * İstemciden gelen değere güvenilmez; üzerine yazılır. Id, servise giden istek başlığına,
 * yanıt başlığına ve hata yanıtlarında kullanılmak üzere exchange özniteliğine konur.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdWebFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String correlationId = CorrelationIds.newId();
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(h -> h.set(CorrelationIds.HEADER, correlationId))
                .build();
        exchange.getAttributes().put(GatewayAttributes.CORRELATION_ID, correlationId);
        // set(): servisin de aynı başlığı eklemesi yanıtta çift değer oluşturmasın
        exchange.getResponse().beforeCommit(() -> {
            exchange.getResponse().getHeaders().set(CorrelationIds.HEADER, correlationId);
            return Mono.empty();
        });
        return chain.filter(exchange.mutate().request(request).build());
    }
}
