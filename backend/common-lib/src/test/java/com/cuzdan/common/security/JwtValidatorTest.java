package com.cuzdan.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.UnauthorizedException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;

class JwtValidatorTest {

    private static final String SECRET = "test-secret-test-secret-test-secret-123";
    private final JwtValidator validator = new JwtValidator(SECRET);

    private static String token(String secret, Instant expiresAt) {
        return Jwts.builder()
                .subject("42")
                .claim(JwtClaimNames.EMAIL, "ali@example.com")
                .claim(JwtClaimNames.ROLE, "USER")
                .id("jti-1")
                .issuedAt(new Date())
                .expiration(Date.from(expiresAt))
                .signWith(Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8)))
                .compact();
    }

    @Test
    void validToken_returnsClaims() {
        JwtClaims claims = validator.validate(token(SECRET, Instant.now().plusSeconds(60)));

        assertThat(claims.userId()).isEqualTo(42L);
        assertThat(claims.email()).isEqualTo("ali@example.com");
        assertThat(claims.role()).isEqualTo("USER");
        assertThat(claims.jti()).isEqualTo("jti-1");
    }

    @Test
    void expiredToken_throwsTokenExpired() {
        String expired = token(SECRET, Instant.now().minusSeconds(60));

        assertThatThrownBy(() -> validator.validate(expired))
                .isInstanceOf(UnauthorizedException.class)
                .extracting(ex -> ((UnauthorizedException) ex).getErrorCode())
                .isEqualTo(CommonErrorCode.AUTH_TOKEN_EXPIRED);
    }

    @Test
    void tokenSignedWithOtherKey_throwsTokenInvalid() {
        String forged = token("another-secret-another-secret-another-1", Instant.now().plusSeconds(60));

        assertThatThrownBy(() -> validator.validate(forged))
                .extracting(ex -> ((UnauthorizedException) ex).getErrorCode())
                .isEqualTo(CommonErrorCode.AUTH_TOKEN_INVALID);
    }

    @Test
    void garbage_throwsTokenInvalid() {
        assertThatThrownBy(() -> validator.validate("not-a-jwt"))
                .extracting(ex -> ((UnauthorizedException) ex).getErrorCode())
                .isEqualTo(CommonErrorCode.AUTH_TOKEN_INVALID);
    }

    @Test
    void shortSecret_isRejectedAtStartup() {
        assertThatThrownBy(() -> new JwtValidator("short"))
                .isInstanceOf(IllegalStateException.class);
    }
}
