package com.cuzdan.group.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.Assert;

/**
 * Önbellek süreleri (plan §10).
 *
 * @param balancesTtl {@code group:balances:{groupId}}; varsayılan 30 dk
 */
@ConfigurationProperties(prefix = "cuzdan.cache")
public record GroupCacheProperties(Duration balancesTtl) {

    public GroupCacheProperties {
        balancesTtl = balancesTtl == null ? Duration.ofMinutes(30) : balancesTtl;
        Assert.isTrue(balancesTtl.isPositive(), "cuzdan.cache.balances-ttl pozitif bir süre olmalı");
    }
}
