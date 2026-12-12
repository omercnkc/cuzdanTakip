package com.cuzdan.group.config;

/**
 * Önbellek adları. Redis anahtarı {@code group:{ad}:{anahtar}}, örn. {@code group:balances:42}.
 */
public final class CacheNames {

    /** Grubun net bakiyeleri; anahtar groupId. TTL {@code cuzdan.cache.balances-ttl}. */
    public static final String BALANCES = "balances";

    private CacheNames() {
    }
}
