package com.cuzdan.auth.token;

import com.cuzdan.auth.config.AuthTokenProperties;
import com.cuzdan.auth.entity.User;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.JwtClaimNames;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Access token üretir (plan §6.1). Doğrulayan taraf common-lib'deki JwtValidator'dır (gateway + servisler);
 * claim adları bu yüzden JwtClaimNames'ten alınır. JwtTokenProviderTest ikisinin uyumunu kontrol eder.
 */
@Component
public class JwtTokenProvider {

    private final SecretKey key;
    private final Duration ttl;
    private final Clock clock;

    public JwtTokenProvider(CommonSecurityProperties securityProperties, AuthTokenProperties tokenProperties,
                            Clock clock) {
        byte[] secret = securityProperties.getJwtSecret().getBytes(StandardCharsets.UTF_8);
        if (secret.length < 32) {
            throw new IllegalStateException("JWT_SECRET en az 32 byte (256 bit) olmalı");
        }
        this.key = Keys.hmacShaKeyFor(secret);
        this.ttl = tokenProperties.accessTokenTtl();
        this.clock = clock;
    }

    public AccessToken generate(User user) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(ttl);
        // jti: logout'ta bu token'ı kara listeye almak için benzersiz kimlik (Faz 1.6)
        String jti = UUID.randomUUID().toString();

        String token = Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim(JwtClaimNames.EMAIL, user.getEmail())
                .claim(JwtClaimNames.ROLE, user.getRole().name())
                .id(jti)
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                // Algoritma açıkça verilir: verilmezse jjwt anahtar uzunluğuna göre HS384/HS512 seçebilir
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        return new AccessToken(token, jti, expiresAt);
    }

    public long ttlSeconds() {
        return ttl.toSeconds();
    }

    public record AccessToken(String value, String jti, Instant expiresAt) {
    }
}
