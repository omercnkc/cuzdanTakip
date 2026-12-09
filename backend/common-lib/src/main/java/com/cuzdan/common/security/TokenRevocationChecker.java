package com.cuzdan.common.security;

/**
 * Access token iptal edilmiş mi (logout, şifre değişimi)? Bu arayüzden bir bean tanımlayan servis
 * (ör. auth-service, Redis'teki auth:blacklist:{jti} anahtarıyla) JwtAuthenticationFilter'da
 * otomatik kullanılır. Bean yoksa filtre yalnızca imza ve süreyi kontrol eder.
 * Gateway kendi kontrolünü ayrıca yapar (Faz 1.10); bu, savunma derinliğidir (plan §6.2).
 */
@FunctionalInterface
public interface TokenRevocationChecker {

    boolean isRevoked(String jti);
}
