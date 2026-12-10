package com.cuzdan.budget.config;

import java.time.Duration;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

/**
 * Önbellek başına TTL (plan §10).
 * <pre>
 * cuzdan.cache:
 *   ttl:
 *     categories: 1h
 *     dashboard: 10m
 * </pre>
 * Yalnızca burada listelenen önbellekler oluşturulur; listede olmayan bir ad kullanılırsa
 * ilk çağrıda hata alınır (TTL'siz, unutulmuş önbellek oluşmaz).
 */
@ConfigurationProperties(prefix = "cuzdan.cache")
public record BudgetCacheProperties(Map<String, Duration> ttl) {

    public BudgetCacheProperties {
        ttl = ttl == null ? Map.of() : Map.copyOf(ttl);
        ttl.forEach((name, duration) -> Assert.isTrue(duration != null && duration.isPositive(),
                () -> "cuzdan.cache.ttl." + name + " pozitif bir süre olmalı"));
    }
}
