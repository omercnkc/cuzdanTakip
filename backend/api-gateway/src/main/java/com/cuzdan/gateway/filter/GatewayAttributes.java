package com.cuzdan.gateway.filter;

/** ServerWebExchange üzerinde filtreler arasında taşınan değerlerin anahtarları. */
public final class GatewayAttributes {

    public static final String CORRELATION_ID = "cuzdan.correlationId";
    /** Doğrulanmış JwtClaims (Faz 1.10'da rate limiter kullanıcı bazlı anahtar için okur). */
    public static final String JWT_CLAIMS = "cuzdan.jwtClaims";

    private GatewayAttributes() {
    }
}
