package com.cuzdan.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.gateway.filter.GatewayAttributes;
import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class RateLimitGlobalFilterTest {

    private static final InetSocketAddress CLIENT = new InetSocketAddress("10.0.0.5", 50000);

    @SuppressWarnings("unchecked")
    private final RateLimiter<Object> userLimiter = mock(RateLimiter.class);
    @SuppressWarnings("unchecked")
    private final RateLimiter<Object> loginLimiter = mock(RateLimiter.class);
    private final RateLimitGlobalFilter filter = new RateLimitGlobalFilter(userLimiter, loginLimiter, new ClientIpResolver(0));

    private final AtomicBoolean forwarded = new AtomicBoolean();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(true);
        return Mono.empty();
    };

    private static Mono<RateLimiter.Response> allow() {
        return Mono.just(new RateLimiter.Response(true, Map.of("X-RateLimit-Remaining", "19")));
    }

    private static Mono<RateLimiter.Response> deny() {
        return Mono.just(new RateLimiter.Response(false, Map.of("X-RateLimit-Remaining", "0")));
    }

    private static void expectTooManyRequests(Mono<Void> result) {
        StepVerifier.create(result).expectErrorSatisfies(ex -> {
            assertThat(((BaseException) ex).getErrorCode()).isEqualTo(CommonErrorCode.TOO_MANY_REQUESTS);
            assertThat(((BaseException) ex).getHttpStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        }).verify();
    }

    @Test
    void authenticatedRequest_usesUserKey() {
        when(userLimiter.isAllowed("user", "user:7")).thenReturn(allow());
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/transactions").remoteAddress(CLIENT));
        exchange.getAttributes().put(GatewayAttributes.JWT_CLAIMS, new JwtClaims(7L, null, "USER", "j", null));

        StepVerifier.create(filter.filter(exchange, chain)).verifyComplete();

        assertThat(forwarded).isTrue();
        assertThat(exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining")).isEqualTo("19");
        verify(loginLimiter, never()).isAllowed(anyString(), anyString());
    }

    @Test
    void anonymousRequest_usesIpKey() {
        when(userLimiter.isAllowed("user", "ip:10.0.0.5")).thenReturn(allow());

        StepVerifier.create(filter.filter(MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/register").remoteAddress(CLIENT)), chain)).verifyComplete();

        assertThat(forwarded).isTrue();
    }

    @Test
    void overUserLimit_is429_andNotForwarded() {
        when(userLimiter.isAllowed("user", "ip:10.0.0.5")).thenReturn(deny());

        expectTooManyRequests(filter.filter(MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/auth/ping").remoteAddress(CLIENT)), chain));
        assertThat(forwarded).isFalse();
    }

    @Test
    void login_checksLoginBucketThenUserBucket() {
        when(loginLimiter.isAllowed("login", "login:10.0.0.5")).thenReturn(allow());
        when(userLimiter.isAllowed("user", "ip:10.0.0.5")).thenReturn(allow());

        StepVerifier.create(filter.filter(MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/login").remoteAddress(CLIENT)), chain)).verifyComplete();

        assertThat(forwarded).isTrue();
        verify(loginLimiter).isAllowed("login", "login:10.0.0.5");
    }

    @Test
    void overLoginLimit_is429_withoutSpendingUserBucket() {
        when(loginLimiter.isAllowed("login", "login:10.0.0.5")).thenReturn(deny());

        expectTooManyRequests(filter.filter(MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/auth/login").remoteAddress(CLIENT)), chain));
        verify(userLimiter, never()).isAllowed(anyString(), anyString());
    }

    @Test
    void forwardedForHeader_isIgnored_soLimitCannotBeBypassed() {
        when(userLimiter.isAllowed("user", "ip:10.0.0.5")).thenReturn(allow());

        StepVerifier.create(filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/auth/ping")
                .header("X-Forwarded-For", "1.2.3.4").remoteAddress(CLIENT)), chain)).verifyComplete();

        verify(userLimiter).isAllowed("user", "ip:10.0.0.5");
    }

    @Test
    void preflightOptions_isNotLimited() {
        StepVerifier.create(filter.filter(MockServerWebExchange.from(
                MockServerHttpRequest.options("/api/auth/login").remoteAddress(CLIENT)), chain)).verifyComplete();

        verify(userLimiter, never()).isAllowed(anyString(), anyString());
        verify(loginLimiter, never()).isAllowed(anyString(), anyString());
    }
}
