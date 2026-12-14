package com.cuzdan.auth.token;

import com.cuzdan.auth.config.AuthTokenProperties;
import com.cuzdan.common.security.AuthRedisKeys;
import java.time.Duration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * Engellenen kullanıcı işareti ({@code auth:banned:{userId}}, Faz 7.1). Gateway her istekte kontrol eder; böylece
 * kullanıcının elindeki access token'lar süreleri dolmadan da reddedilir. TTL access token ömrü kadardır: o süreden
 * sonra eski token'lar zaten geçersizdir ve yenisi alınamaz (refresh token'lar silinir, giriş USER_BANNED).
 */
@Service
public class BannedUserStore {

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public BannedUserStore(StringRedisTemplate redis, AuthTokenProperties properties) {
        this.redis = redis;
        this.ttl = properties.accessTokenTtl();
    }

    public void ban(Long userId) {
        redis.opsForValue().set(AuthRedisKeys.banned(userId), "1", ttl);
    }

    /** Engel kaldırılınca hemen silinir: kullanıcı tekrar giriş yapınca yeni token'ı reddedilmesin. */
    public void unban(Long userId) {
        redis.delete(AuthRedisKeys.banned(userId));
    }
}
