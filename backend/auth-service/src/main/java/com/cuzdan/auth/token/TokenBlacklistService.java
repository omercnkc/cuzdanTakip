package com.cuzdan.auth.token;

import com.cuzdan.common.security.AuthRedisKeys;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Logout edilen access token'ları kara listeye yazar. Kontrolü gateway yapar (Faz 1.10).
 * Kayıt yalnızca token'ın kalan ömrü kadar tutulur: sonrasında token zaten süresi dolduğu için geçersizdir.
 */
@Service
public class TokenBlacklistService {

    private final StringRedisTemplate redis;
    private final Clock clock;

    public TokenBlacklistService(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    public void blacklist(String jti, Instant expiresAt) {
        if (jti == null || expiresAt == null) {
            return;
        }
        Duration remaining = Duration.between(clock.instant(), expiresAt);
        if (remaining.isNegative() || remaining.isZero()) {
            return; // süresi zaten dolmuş
        }
        redis.opsForValue().set(AuthRedisKeys.blacklist(jti), "1", remaining);
    }
}
