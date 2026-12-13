package com.cuzdan.notification.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Zamanlanmış işler ve kilitleri (plan §12; budget ve group ile aynı kurgu). Kilit Redis'te
 * {@code job-lock:notification:{jobAdı}}: servisin iki kopyası aynı saatte tetiklense de işi yalnızca biri yapar.
 * {@code jobs.enabled=false} ise cron'lar kurulmaz (entegrasyon testleri job'u doğrudan çağırır).
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = "PT10M")
public class SchedulingConfig {

    @Bean
    public LockProvider lockProvider(RedisConnectionFactory connectionFactory) {
        return new RedisLockProvider.Builder(connectionFactory)
                .keyPrefix("job-lock")
                .environment("notification")
                .safeUpdate(true)
                .build();
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnBooleanProperty(name = "jobs.enabled", matchIfMissing = true)
    static class CronScheduling {
    }
}
