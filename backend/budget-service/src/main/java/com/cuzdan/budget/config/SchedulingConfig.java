package com.cuzdan.budget.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.redis.spring.RedisLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Zamanlanmış işler ve kilitleri (plan §12).
 *
 * <ul>
 *   <li><b>Kilit (ShedLock + Redis):</b> {@code @SchedulerLock} taşıyan bir metot çağrılmadan önce Redis'te
 *       {@code job-lock:budget:{jobAdı}} anahtarı {@code SET NX PX} ile alınır. Servisin iki kopyası aynı anda
 *       tetiklense de anahtarı yalnızca biri alır; diğeri metodu çalıştırmadan geçer. Kilit, job bitince
 *       ({@code lockAtLeastFor} dolduysa) bırakılır; kopya çökerse {@code lockAtMostFor} sonunda kendiliğinden düşer.</li>
 *   <li><b>Zamanlama:</b> {@code jobs.enabled=false} ise cron'lar hiç kurulmaz (entegrasyon testleri). Kilit
 *       yine çalışır: dev profilindeki elle tetikleme (3.8) de aynı kilitten geçer.</li>
 *   <li><b>Saat dilimi:</b> her job {@code @Scheduled(zone = TimeConfig.BUSINESS_ZONE_ID)} ile Türkiye saatine
 *       göre çalışır; "her gün 00:10" sunucu UTC'de olsa da Türkiye'de 00:10'dur.</li>
 * </ul>
 */
@Configuration
@EnableSchedulerLock(defaultLockAtMostFor = SchedulingConfig.DEFAULT_LOCK_AT_MOST_FOR)
public class SchedulingConfig {

    /** Redis anahtar biçimi {@code job-lock:budget:{jobAdı}}: servisler aynı Redis'i paylaşır, kilitleri karışmaz. */
    static final String LOCK_KEY_PREFIX = "job-lock";
    static final String LOCK_ENVIRONMENT = "budget";

    /** Job'un kendi değeri yoksa: en uzun job'dan uzun, çöken kopyanın kilidini makul sürede bırakacak kadar kısa. */
    static final String DEFAULT_LOCK_AT_MOST_FOR = "PT30M";

    @Bean
    public LockProvider lockProvider(RedisConnectionFactory connectionFactory) {
        return new RedisLockProvider.Builder(connectionFactory)
                .keyPrefix(LOCK_KEY_PREFIX)
                .environment(LOCK_ENVIRONMENT)
                // Kilit uzatma/bırakma yalnızca anahtarın değeri hâlâ bu kopyanınsa yapılır: süresi dolup başka
                // kopyaya geçmiş bir kilidi geç biten eski kopya silemez
                .safeUpdate(true)
                .build();
    }

    @Configuration
    @EnableScheduling
    @ConditionalOnBooleanProperty(name = "jobs.enabled", matchIfMissing = true)
    static class CronScheduling {
    }
}
