package com.cuzdan.common.security;

/**
 * auth-service'in yazıp gateway'in okuduğu Redis anahtarları (plan §6.1, §10).
 * Önekler tek yerde: iki taraf farklı yazarsa kara liste sessizce çalışmaz.
 */
public final class AuthRedisKeys {

    /** {@code auth:blacklist:{jti}} → logout edilmiş access token; TTL = token'ın kalan ömrü. */
    public static final String BLACKLIST_PREFIX = "auth:blacklist:";

    /**
     * {@code auth:banned:{userId}} → admin tarafından engellenmiş kullanıcı (Faz 7.1). Kullanıcının elindeki tüm access
     * token'ların jti'si bilinmediği için kullanıcı bazında tutulur; TTL = access token ömrü (o süreden sonra eski token'lar
     * zaten geçersizdir, yenisi de alınamaz: refresh token'lar silinir, giriş USER_BANNED ile reddedilir).
     */
    public static final String BANNED_PREFIX = "auth:banned:";

    private AuthRedisKeys() {
    }

    public static String blacklist(String jti) {
        return BLACKLIST_PREFIX + jti;
    }

    public static String banned(Long userId) {
        return BANNED_PREFIX + userId;
    }
}
