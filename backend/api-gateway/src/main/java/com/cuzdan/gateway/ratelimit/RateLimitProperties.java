package com.cuzdan.gateway.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Rate limiter ayarları (plan §6.3). Token bucket: kova saniyede {@code replenishRate} jeton dolar,
 * en fazla {@code burstCapacity} jeton tutar, her istek {@code requestedTokens} jeton harcar.
 * <pre>
 * cuzdan.gateway.rate-limit:
 *   user:  { replenish-rate: 20, burst-capacity: 40, requested-tokens: 1 }   # saniyede 20
 *   login: { replenish-rate: 1,  burst-capacity: 60, requested-tokens: 6 }   # dakikada 10
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.gateway.rate-limit")
public record RateLimitProperties(Bucket user, Bucket login) {

    public RateLimitProperties {
        user = user == null ? new Bucket(20, 40, 1) : user;
        login = login == null ? new Bucket(1, 60, 6) : login;
    }

    public record Bucket(int replenishRate, long burstCapacity, int requestedTokens) {

        public Bucket {
            if (replenishRate < 1 || requestedTokens < 1 || burstCapacity < requestedTokens) {
                throw new IllegalArgumentException(
                        "Rate limit ayarı geçersiz: replenish-rate ≥ 1, requested-tokens ≥ 1, "
                                + "burst-capacity ≥ requested-tokens olmalı");
            }
        }
    }
}
