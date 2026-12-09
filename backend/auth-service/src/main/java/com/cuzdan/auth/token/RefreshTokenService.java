package com.cuzdan.auth.token;

import com.cuzdan.auth.config.AuthTokenProperties;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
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

    /**
     * Token'ı tek kullanımlık olarak tüketir (rotasyon, Faz 1.6) ve sahibinin id'sini döner.
     * GETDEL atomiktir: aynı token'la eşzamanlı iki istekten yalnızca biri id'yi alır.
     * Süresi dolmuş, daha önce kullanılmış veya biçimi bozuk token için boş döner.
     */
    public Optional<Long> consume(String token) {
        if (!isWellFormed(token)) {
            return Optional.empty();
        }
        String userId = redis.opsForValue().getAndDelete(TOKEN_KEY_PREFIX + token);
        if (userId == null) {
            return Optional.empty();
        }
        redis.opsForSet().remove(USER_KEY_PREFIX + userId, token);
        return Optional.of(Long.valueOf(userId));
    }

    /** Logout: token yalnızca verilen kullanıcıya aitse silinir. */
    public void revoke(String token, Long userId) {
        if (!isWellFormed(token)) {
            return;
        }
        String key = TOKEN_KEY_PREFIX + token;
        if (String.valueOf(userId).equals(redis.opsForValue().get(key))) {
            redis.delete(key);
            redis.opsForSet().remove(USER_KEY_PREFIX + userId, token);
        }
    }

    /**
     * Kullanıcının tüm refresh token'larını siler: şifre değiştirme (Faz 1.7), admin engellemesi (Faz 7.1).
     * Kümedeki süresi dolmuş token'lar için DEL zararsızdır (anahtar zaten yoktur).
     */
    public void revokeAll(Long userId) {
        String userKey = USER_KEY_PREFIX + userId;
        Set<String> tokens = redis.opsForSet().members(userKey);
        if (tokens != null && !tokens.isEmpty()) {
            redis.delete(tokens.stream().map(token -> TOKEN_KEY_PREFIX + token).toList());
        }
        redis.delete(userKey);
    }

    public Duration ttl() {
        return ttl;
    }

    /** Cookie'den gelen değer kullanıcı kontrolündedir; UUID değilse Redis'e hiç sorulmaz. */
    private static boolean isWellFormed(String token) {
        if (token == null || token.length() != 36) {
            return false;
        }
        try {
            UUID.fromString(token);
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }
}
