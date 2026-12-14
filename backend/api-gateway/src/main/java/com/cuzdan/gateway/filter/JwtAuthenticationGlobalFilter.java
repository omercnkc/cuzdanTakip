package com.cuzdan.gateway.filter;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.UnauthorizedException;
import com.cuzdan.common.security.AuthRedisKeys;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.CurrentUserRoles;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.common.security.JwtValidator;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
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
 * Kara liste (Faz 1.10): logout / şifre değişimiyle iptal edilen token'ın jti'si auth-service tarafından
 * {@code auth:blacklist:{jti}} olarak yazılır; burada varsa 401 AUTH_TOKEN_REVOKED.
 * Engelleme (Faz 7.1): admin bir kullanıcıyı engelleyince {@code auth:banned:{userId}} yazılır; o kullanıcının
 * henüz süresi dolmamış tüm token'ları da aynı 401 ile reddedilir. Frontend 401'de refresh dener; refresh token'lar
 * silindiği için o da başarısız olur ve kullanıcı giriş ekranına düşer (girişte USER_BANNED mesajını görür).
 * Redis'e ulaşılamazsa istek geçirilir (fail-open) ve hata loglanır: Redis kesintisinde tüm kullanıcıları
 * dışarı atmak yerine, iptal edilmiş bir token'ın en fazla kalan ömrü (≤ 15 dk) kadar çalışması kabul edilir.
 */
@Component
@EnableConfigurationProperties(GatewaySecurityProperties.class)
public class JwtAuthenticationGlobalFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationGlobalFilter.class);
    private static final String BEARER = "Bearer ";

    private final JwtValidator jwtValidator;
    private final ReactiveStringRedisTemplate redis;
    private final List<PathPattern> publicPatterns;
    private final List<PathPattern> adminPatterns;

    public JwtAuthenticationGlobalFilter(JwtValidator jwtValidator, ReactiveStringRedisTemplate redis,
                                         CommonSecurityProperties commonProperties,
                                         GatewaySecurityProperties gatewayProperties) {
        this.jwtValidator = jwtValidator;
        this.redis = redis;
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
        JwtClaims verified = claims;
        return isRevoked(claims).flatMap(revoked -> {
            if (revoked) {
                return Mono.error(new UnauthorizedException(CommonErrorCode.AUTH_TOKEN_REVOKED));
            }
            exchange.getAttributes().put(GatewayAttributes.JWT_CLAIMS, verified);
            return chain.filter(exchange);
        });
    }

    /** Token kara listede mi ya da sahibi engelli mi? İki anahtar paralel sorulur (Mono.zip). */
    private Mono<Boolean> isRevoked(JwtClaims claims) {
        Mono<Boolean> blacklisted = claims.jti() == null ? Mono.just(false) : exists(AuthRedisKeys.blacklist(claims.jti()));
        Mono<Boolean> banned = claims.userId() == null ? Mono.just(false) : exists(AuthRedisKeys.banned(claims.userId()));
        return Mono.zip(blacklisted, banned, Boolean::logicalOr);
    }

    private Mono<Boolean> exists(String key) {
        return redis.hasKey(key)
                .defaultIfEmpty(false)
                .onErrorResume(ex -> {
                    log.error("İptal kontrolü yapılamadı (Redis, {}), istek geçiriliyor: {}", key, ex.toString());
                    return Mono.just(false);
                });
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
