package com.cuzdan.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.cuzdan.common.exception.CommonErrorCode;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtAuthenticationFilterTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hs256!";

    private final SecurityErrorWriter errorWriter = mock(SecurityErrorWriter.class);
    private final JwtAuthenticationFilter filter = new JwtAuthenticationFilter(
            new JwtValidator(SECRET), errorWriter, List.of("/api/auth/refresh", "/api/*/ping/**"), null);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static String token(Instant expiresAt) {
        return Jwts.builder().subject("7").claim(JwtClaimNames.ROLE, "USER").id("jti-1")
                .expiration(Date.from(expiresAt))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
                .compact();
    }

    private static MockHttpServletRequest request(String path, String token) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", path);
        if (token != null) {
            request.addHeader("Authorization", "Bearer " + token);
        }
        return request;
    }

    @Test
    void validToken_authenticatesUser() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/users/me", token(Instant.now().plusSeconds(60))),
                new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(CurrentUser.currentId()).isEqualTo(7L);
    }

    @Test
    void expiredToken_onProtectedPath_isRejected() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/users/me", token(Instant.now().minusSeconds(60))),
                new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).as("zincir devam etmemeli").isNull();
        verify(errorWriter).write(any(), any(), eq(CommonErrorCode.AUTH_TOKEN_EXPIRED));
    }

    @Test
    void expiredToken_onPublicPath_continuesAnonymously() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        // Frontend süresi dolmuş token'la refresh yapar; bu istek kesilmemeli
        filter.doFilter(request("/api/auth/refresh", token(Instant.now().minusSeconds(60))),
                new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verify(errorWriter, never()).write(any(), any(), any());
    }

    @Test
    void revokedToken_onProtectedPath_isRejected() throws Exception {
        JwtAuthenticationFilter withChecker = new JwtAuthenticationFilter(new JwtValidator(SECRET), errorWriter,
                List.of("/api/auth/refresh"), "jti-1"::equals);
        MockFilterChain chain = new MockFilterChain();

        withChecker.doFilter(request("/api/users/me", token(Instant.now().plusSeconds(60))),
                new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNull();
        verify(errorWriter).write(any(), any(), eq(CommonErrorCode.AUTH_TOKEN_REVOKED));
    }

    @Test
    void notRevokedToken_passesChecker() throws Exception {
        JwtAuthenticationFilter withChecker = new JwtAuthenticationFilter(new JwtValidator(SECRET), errorWriter,
                List.of(), jti -> false);
        MockFilterChain chain = new MockFilterChain();

        withChecker.doFilter(request("/api/users/me", token(Instant.now().plusSeconds(60))),
                new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }

    @Test
    void garbageToken_onPublicWildcardPath_continuesAnonymously() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/api/budget/ping", "bozuk.token"), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
    }
}
