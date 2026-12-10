package com.cuzdan.budget.config;

/**
 * Önbellek adları (plan §10). {@code @Cacheable(CacheNames.CATEGORIES)} şeklinde kullanılır;
 * her adın TTL'si application.yml'de {@code cuzdan.cache.ttl} altında tanımlı olmalıdır.
 * Redis anahtarı: {@code budget:{ad}:{anahtar}}, örn. {@code budget:categories:42}.
 */
public final class CacheNames {

    /** Kullanıcının görebildiği kategoriler (sistem + kendi); anahtar userId. TTL 1 saat. */
    public static final String CATEGORIES = "categories";

    /** Dashboard özeti; anahtar {@code {userId}:{yyyy-MM}}. TTL 10 dk (Faz 4). */
    public static final String DASHBOARD = "dashboard";

    /** Grafik verileri; anahtar {@code {userId}:{rapor}:{parametreHash}}. TTL 10 dk (Faz 4). */
    public static final String REPORT = "report";

    private CacheNames() {
    }
}
