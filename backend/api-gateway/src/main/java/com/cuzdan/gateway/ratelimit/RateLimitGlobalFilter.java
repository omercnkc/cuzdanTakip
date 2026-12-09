package com.cuzdan.gateway.ratelimit;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.gateway.filter.GatewayAttributes;
import java.net.InetSocketAddress;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Redis tabanlı rate limit (Faz 1.10, plan §6.3). JWT filtresinden SONRA çalışır, böylece
 * token'lı isteklerde kullanıcı id'si bilinir.
 * <ul>
 *   <li>POST /api/auth/login → {@code login:{ip}} kovası (IP başına dakikada 10)</li>
 *   <li>token'lı istek → {@code user:{userId}}, token'sız → {@code ip:{ip}} (saniyede 20)</li>
 * </ul>
 * Anahtarlar öneklidir: login isteği iki kovaya birden girer ve önek olmasa ikisi aynı Redis
 * anahtarını paylaşırdı. Hazır RequestRateLimiter filtresi 429'u boş gövdeyle döndüğü için
 * RedisRateLimiter burada doğrudan çağrılır; hata GatewayErrorHandler'da standart ErrorResponse olur.
 * Redis'e ulaşılamazsa RedisRateLimiter isteğe izin verir (erişilebilirlik öncelikli).
 */
@Component
public class RateLimitGlobalFilter implements GlobalFilter, Ordered {

    static final String LOGIN_PATH = "/api/auth/login";

    private final RateLimiter<?> userRateLimiter;
    private final RateLimiter<?> loginRateLimiter;

    public RateLimitGlobalFilter(@Qualifier("userRateLimiter") RateLimiter<?> userRateLimiter,
                                 @Qualifier("loginRateLimiter") RateLimiter<?> loginRateLimiter) {
        this.userRateLimiter = userRateLimiter;
        this.loginRateLimiter = loginRateLimiter;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        var request = exchange.getRequest();
        if (HttpMethod.OPTIONS.equals(request.getMethod())) {
            return chain.filter(exchange);
        }
        String ip = clientIp(exchange);
        boolean isLogin = HttpMethod.POST.equals(request.getMethod())
                && LOGIN_PATH.equals(request.getPath().pathWithinApplication().value());

        Mono<Boolean> loginAllowed = isLogin ? check(exchange, loginRateLimiter, "login", "login:" + ip)
                : Mono.just(true);
        return loginAllowed
                .flatMap(allowed -> allowed ? check(exchange, userRateLimiter, "user", generalKey(exchange, ip))
                        : Mono.just(false))
                .flatMap(allowed -> allowed ? chain.filter(exchange)
                        : Mono.error(new BaseException(CommonErrorCode.TOO_MANY_REQUESTS)));
    }

    /** JWT filtresinden sonra, rota yönlendirmesinden önce. */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }

    private static Mono<Boolean> check(ServerWebExchange exchange, RateLimiter<?> limiter, String bucket, String key) {
        return limiter.isAllowed(bucket, key).map(response -> {
            // X-RateLimit-Remaining vb. başlıklar: frontend ne kadar hakkı kaldığını görebilir
            response.getHeaders().forEach((name, value) -> exchange.getResponse().getHeaders().set(name, value));
            return response.isAllowed();
        });
    }

    private static String generalKey(ServerWebExchange exchange, String ip) {
        JwtClaims claims = exchange.getAttribute(GatewayAttributes.JWT_CLAIMS);
        return claims != null ? "user:" + claims.userId() : "ip:" + ip;
    }

    /**
     * Doğrudan bağlantının adresi. X-Forwarded-For bilerek okunmaz: istemci bu başlığı istediği gibi
     * yazabilir ve her istekte farklı IP göstererek sınırı atlatabilirdi. Gateway bir proxy (nginx)
     * arkasına alındığında (Faz 8) güvenilen proxy sayısıyla XForwardedRemoteAddressResolver kullanılmalı.
     */
    private static String clientIp(ServerWebExchange exchange) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        return remote != null && remote.getAddress() != null ? remote.getAddress().getHostAddress() : "unknown";
    }
}
