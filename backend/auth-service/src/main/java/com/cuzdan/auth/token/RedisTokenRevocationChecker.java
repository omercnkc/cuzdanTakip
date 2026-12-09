package com.cuzdan.auth.token;

import com.cuzdan.common.security.AuthRedisKeys;
import com.cuzdan.common.security.TokenRevocationChecker;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * auth-service'te kara liste kontrolü (savunma derinliği, plan §6.2). common-lib'deki
 * JwtAuthenticationFilter bu bean'i otomatik bulur. Logout sonrası eski access token
 * auth-service'e ulaşırsa 401 AUTH_TOKEN_REVOKED alır. Gateway ayrıca kontrol eder (Faz 1.10).
 */
@Component
public class RedisTokenRevocationChecker implements TokenRevocationChecker {

    private final StringRedisTemplate redis;

    public RedisTokenRevocationChecker(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean isRevoked(String jti) {
        return Boolean.TRUE.equals(redis.hasKey(AuthRedisKeys.blacklist(jti)));
    }
}
