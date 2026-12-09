package com.cuzdan.common.security;

/**
 * auth-service'in yazıp gateway'in okuduğu Redis anahtarları (plan §6.1, §10).
 * Önekler tek yerde: iki taraf farklı yazarsa kara liste sessizce çalışmaz.
 */
public final class AuthRedisKeys {

    /** {@code auth:blacklist:{jti}} → logout edilmiş access token; TTL = token'ın kalan ömrü. */
    public static final String BLACKLIST_PREFIX = "auth:blacklist:";

    private AuthRedisKeys() {
    }

    public static String blacklist(String jti) {
        return BLACKLIST_PREFIX + jti;
    }
}
