package com.cuzdan.gateway.filter;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.net.URLDecoder;
import java.util.ArrayDeque;
import java.util.Deque;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * /internal/** servisler arası uçlardır ve dışarıya kapalıdır (plan §6.2). Rota eşleşmesinden ÖNCE
 * çalışır; varlıklarını sızdırmamak için 403 değil 404 döner. Kodlanmış (%2F, %69 vb.) ve büyük/küçük
 * harf varyasyonlarıyla atlatılmasın diye yol çözülüp küçük harfe çevrilerek kontrol edilir.
 * Nokta segmentleri de ("/api/auth/../../internal/x", "/./internal/x") çözülür: gateway yolu olduğu gibi
 * iletir, arka servisteki Tomcat ise normalleştirip /internal/x'e ulaştırırdı.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class InternalPathBlockingWebFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String rawPath = exchange.getRequest().getPath().pathWithinApplication().value();
        String decoded = URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8)
                .toLowerCase(Locale.ROOT);
        String path = removeDotSegments(decoded);
        if (path.equals("/internal") || path.startsWith("/internal/")) {
            return Mono.error(new ResourceNotFoundException(CommonErrorCode.ROUTE_NOT_FOUND));
        }
        return chain.filter(exchange);
    }

    /**
     * RFC 3986 §5.2.4'ün sade hali: boş ("//") ve "." segmentleri atılır, ".." bir öncekini siler
     * (kökün üstüne çıkamaz). Sonuç "/" ile başlar, sonda "/" olmaz: "/internal/" → "/internal".
     */
    static String removeDotSegments(String path) {
        Deque<String> segments = new ArrayDeque<>();
        for (String segment : path.split("/")) {
            switch (segment) {
                case "", "." -> { }
                case ".." -> segments.pollLast();
                default -> segments.addLast(segment);
            }
        }
        return "/" + String.join("/", segments);
    }
}
