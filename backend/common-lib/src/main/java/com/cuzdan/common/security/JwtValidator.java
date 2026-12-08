package com.cuzdan.common.security;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.UnauthorizedException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;

/**
 * HS256 access token doğrulayıcı. Web katmanından bağımsızdır; hem servlet servislerinde
 * (JwtAuthenticationFilter) hem reaktif gateway'de kullanılır.
 * Kara liste (logout) kontrolü burada değil, Redis'e erişen gateway'de yapılır (Faz 1.10).
 */
public class JwtValidator {

    private final SecretKey key;

    public JwtValidator(String secret) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET en az 32 byte (256 bit) olmalı");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
    }

    /**
     * @throws UnauthorizedException AUTH_TOKEN_EXPIRED (süresi dolmuş) veya AUTH_TOKEN_INVALID (imza/format hatalı)
     */
    public JwtClaims validate(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String subject = claims.getSubject();
            String role = claims.get(JwtClaimNames.ROLE, String.class);
            if (subject == null || role == null) {
                throw new UnauthorizedException(CommonErrorCode.AUTH_TOKEN_INVALID);
            }
            return new JwtClaims(Long.valueOf(subject), claims.get(JwtClaimNames.EMAIL, String.class), role,
                    claims.getId(), claims.getExpiration() == null ? null : claims.getExpiration().toInstant());
        } catch (ExpiredJwtException ex) {
            throw new UnauthorizedException(CommonErrorCode.AUTH_TOKEN_EXPIRED, ex);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new UnauthorizedException(CommonErrorCode.AUTH_TOKEN_INVALID, ex);
        }
    }
}
