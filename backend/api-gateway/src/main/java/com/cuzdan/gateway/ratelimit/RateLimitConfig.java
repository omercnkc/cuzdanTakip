package com.cuzdan.gateway.ratelimit;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * İki ayrı kova. RedisRateLimiter Spring bean'i olmalıdır: Redis bağlantısını ve atomik Lua betiğini
 * ApplicationContext'ten alır. Gateway'in hazır RequestRateLimiter fabrikası tek bir varsayılan
 * RateLimiter beklediği için biri @Primary işaretlenir (yoksa uygulama açılmaz).
 */
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    @Bean
    @Primary
    public RedisRateLimiter userRateLimiter(RateLimitProperties properties) {
        return create(properties.user());
    }

    @Bean
    public RedisRateLimiter loginRateLimiter(RateLimitProperties properties) {
        return create(properties.login());
    }

    private static RedisRateLimiter create(RateLimitProperties.Bucket bucket) {
        return new RedisRateLimiter(bucket.replenishRate(), bucket.burstCapacity(), bucket.requestedTokens());
    }
}
