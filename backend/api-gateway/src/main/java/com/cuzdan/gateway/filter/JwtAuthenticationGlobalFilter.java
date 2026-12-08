package com.cuzdan.gateway.filter;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.UnauthorizedException;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.CurrentUserRoles;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.common.security.JwtValidator;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

/**
 * Eşleşen her rotada çalışır: açık yollar hariç geçerli bir Bearer token ister,
 * admin yollarında ADMIN rolü arar. Token servise aynen iletilir; servis de kendisi doğrular.
 * Hatalar Mono.error ile GatewayErrorHandler'a bırakılır (standart ErrorResponse).
 * Faz 1.10: Redis kara liste (logout edilmiş jti) kontrolü buraya eklenecek.
 */
@Component
@EnableConfigurationProperties(GatewaySecurityProperties.class)
public class JwtAuthenticationGlobalFilter implements GlobalFilter, Ordered {

    private static final String BEARER = "Bearer ";

    private final JwtValidator jwtValidator;
    private final List<PathPattern> publicPatterns;
    private final List<PathPattern> adminPatterns;

    public JwtAuthenticationGlobalFilter(JwtValidator jwtValidator, CommonSecurityProperties commonProperties,
                                         GatewaySecurityProperties gatewayProperties) {
        this.jwtValidator = jwtValidator;
        List<String> publicPaths = new ArrayList<>(commonProperties.allPublicPaths());
        publicPaths.addAll(gatewayProperties.getPublicPaths());
        this.publicPatterns = parse(publicPaths);
        this.adminPatterns = parse(gatewayProperties.getAdminPaths());
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();
        PathContainer path = request.getPath().pathWithinApplication();
        if (HttpMethod.OPTIONS.equals(request.getMethod()) || matches(publicPatterns, path)) {
            return chain.filter(exchange);
        }

        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER)) {
            return Mono.error(new UnauthorizedException(CommonErrorCode.UNAUTHORIZED));
        }
        JwtClaims claims;
        try {
            claims = jwtValidator.validate(header.substring(BEARER.length()).trim());
        } catch (UnauthorizedException ex) {
            return Mono.error(ex);
        }
        if (matches(adminPatterns, path) && !CurrentUserRoles.ADMIN.equals(claims.role())) {
            return Mono.error(new ForbiddenException(CommonErrorCode.ACCESS_DENIED));
        }
        exchange.getAttributes().put(GatewayAttributes.JWT_CLAIMS, claims);
        return chain.filter(exchange);
    }

    /** Rota yönlendirmesinden önce, diğer gateway filtrelerinin başında çalışsın. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 10;
    }

    private static boolean matches(List<PathPattern> patterns, PathContainer path) {
        return patterns.stream().anyMatch(p -> p.matches(path));
    }

    private static List<PathPattern> parse(List<String> paths) {
        PathPatternParser parser = PathPatternParser.defaultInstance;
        return paths.stream().map(parser::parse).toList();
    }
}
