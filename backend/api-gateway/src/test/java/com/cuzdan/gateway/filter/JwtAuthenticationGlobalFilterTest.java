package com.cuzdan.gateway.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.JwtClaimNames;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.common.security.JwtValidator;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class JwtAuthenticationGlobalFilterTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hs256!";

    private final ReactiveStringRedisTemplate redis = mock(ReactiveStringRedisTemplate.class);
    private final JwtAuthenticationGlobalFilter filter;
    private final AtomicBoolean forwarded = new AtomicBoolean();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(true);
        return Mono.empty();
    };

    JwtAuthenticationGlobalFilterTest() {
        GatewaySecurityProperties gateway = new GatewaySecurityProperties();
        gateway.setPublicPaths(List.of("/api/auth/login"));
        filter = new JwtAuthenticationGlobalFilter(new JwtValidator(SECRET), redis, new CommonSecurityProperties(),
                gateway);
        when(redis.hasKey(anyString())).thenReturn(Mono.just(false));
    }

    private static String token(String role, String jti) {
        return Jwts.builder().subject("7").claim(JwtClaimNames.ROLE, role).id(jti)
                .expiration(Date.from(Instant.now().plusSeconds(600)))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
    }

    private static MockServerWebExchange exchange(String path, String token) {
        var request = MockServerHttpRequest.get(path);
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return MockServerWebExchange.from(request);
    }

    private static void expectError(Mono<Void> result, CommonErrorCode code) {
        StepVerifier.create(result)
                .expectErrorSatisfies(ex -> assertThat(((BaseException) ex).getErrorCode()).isEqualTo(code))
                .verify();
    }

    @Test
    void validToken_isForwarded_withClaimsAttribute() {
        MockServerWebExchange exchange = exchange("/api/transactions", token("USER", "jti-1"));

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        assertThat(forwarded).isTrue();
        JwtClaims claims = exchange.getAttribute(GatewayAttributes.JWT_CLAIMS);
        assertThat(claims.userId()).isEqualTo(7L);
        verify(redis).hasKey("auth:blacklist:jti-1");
        verify(redis).hasKey("auth:banned:7");
    }

    @Test
    void bannedUser_anyOfTheirTokensIsRejected() {
        when(redis.hasKey("auth:banned:7")).thenReturn(Mono.just(true));

        expectError(filter.filter(exchange("/api/transactions", token("USER", "jti-baska-cihaz")), chain),
                CommonErrorCode.AUTH_TOKEN_REVOKED);
        assertThat(forwarded).isFalse();
    }

    @Test
    void blacklistedToken_isRejected() {
        when(redis.hasKey("auth:blacklist:jti-1")).thenReturn(Mono.just(true));

        expectError(filter.filter(exchange("/api/transactions", token("USER", "jti-1")), chain),
                CommonErrorCode.AUTH_TOKEN_REVOKED);
        assertThat(forwarded).isFalse();
    }

    @Test
    void redisDown_failsOpen() {
        when(redis.hasKey(anyString())).thenReturn(Mono.error(new RedisConnectionFailureException("kapalı")));

        StepVerifier.create(filter.filter(exchange("/api/transactions", token("USER", "jti-1")), chain))
                .verifyComplete();
        assertThat(forwarded).isTrue();
    }

    @Test
    void noToken_isRejected_withoutRedisCall() {
        expectError(filter.filter(exchange("/api/transactions", null), chain), CommonErrorCode.UNAUTHORIZED);
        verify(redis, never()).hasKey(anyString());
    }

    @Test
    void publicPath_skipsTokenAndBlacklist() {
        StepVerifier.create(filter.filter(exchange("/api/auth/login", null), chain)).verifyComplete();

        assertThat(forwarded).isTrue();
        verify(redis, never()).hasKey(anyString());
    }

    @Test
    void adminPath_withUserRole_isForbidden() {
        expectError(filter.filter(exchange("/api/admin/users", token("USER", "jti-1")), chain),
                CommonErrorCode.ACCESS_DENIED);
    }
}
