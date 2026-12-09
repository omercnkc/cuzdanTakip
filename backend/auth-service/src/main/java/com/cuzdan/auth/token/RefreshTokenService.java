package com.cuzdan.auth.token;

import com.cuzdan.auth.config.AuthTokenProperties;
import java.time.Duration;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Refresh token'lar Redis'te tutulur (plan §6.1, §10); TTL dolunca kendiliğinden silinir.
 * <ul>
 *   <li>{@code auth:refresh:{token}} → userId: refresh isteğinde token'ın sahibini bulmak için</li>
 *   <li>{@code auth:user-refresh:{userId}} → token kümesi: kullanıcının tüm oturumlarını kapatmak için
 *       (admin engellemesi, Faz 7.1)</li>
 * </ul>
 */
@Service
public class RefreshTokenService {

    static final String TOKEN_KEY_PREFIX = "auth:refresh:";
    static final String USER_KEY_PREFIX = "auth:user-refresh:";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RefreshTokenService(StringRedisTemplate redis, AuthTokenProperties properties) {
        this.redis = redis;
        this.ttl = properties.refreshTokenTtl();
    }

    /** Yeni refresh token üretir ve kaydeder. Token rastgele UUID'dir; içinde bilgi taşımaz. */
    public String create(Long userId) {
        String token = UUID.randomUUID().toString();
        redis.opsForValue().set(TOKEN_KEY_PREFIX + token, String.valueOf(userId), ttl);

        String userKey = USER_KEY_PREFIX + userId;
        redis.opsForSet().add(userKey, token);
        redis.expire(userKey, ttl); // küme, kullanıcının son token'ı kadar yaşar
        return token;
    }

    public Duration ttl() {
        return ttl;
    }
}
