package com.cuzdan.notification.job;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Her gün 03:00 (plan §12): okunmuş ve {@code retention}'dan (90 gün) eski bildirimleri siler. Okunmamışlar ne kadar
 * eski olursa olsun kalır: kullanıcı görmediği bir bildirimi kaybetmez. Okunmuş bildirim okunmamış sayısını
 * etkilemediği için Redis cache'ine dokunulmaz. Olay üretmez.
 * <p>
 * Silme {@code batchSize}'lık parçalarla yapılır ({@code DELETE ... ORDER BY id LIMIT n}) ve her parça kendi başına
 * commit edilir (işlem yok, JDBC autocommit): yüz binlerce satırlık tek DELETE uzun süre kilit tutar, undo log'u
 * şişirir ve o sırada yeni bildirim yazan tüketiciyi bekletirdi. Yarıda kesilirse silinenler silinmiş kalır,
 * kalanını ertesi gün devam ettirir. Sınır anı ({@code cutoff}) başta bir kez hesaplanır: iş uzasa da kural değişmez.
 * <p>
 * Cron'u {@link JobScheduler} tetikler: kilit Spring proxy'sinde uygulanır, aynı sınıf içinden çağrı proxy'yi
 * atlardı.
 */
@Slf4j
@Component
public class NotificationCleanupJob {

    public static final String NAME = "notificationCleanupJob";
    private static final String DELETE_SQL = "DELETE FROM notifications WHERE is_read = TRUE AND created_at < ? "
            + "ORDER BY id LIMIT ?";

    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;

    public NotificationCleanupJob(JdbcTemplate jdbcTemplate, Clock clock,
                                  @Value("${jobs.notification-cleanup.retention}") Duration retention,
                                  @Value("${jobs.notification-cleanup.batch-size}") int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("jobs.notification-cleanup.batch-size en az 1 olmalı");
        }
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
        this.retention = retention;
        this.batchSize = batchSize;
    }

    /**
     * @return silinen bildirim sayısı; kilit başka bir kopyadaysa ShedLock metodu çalıştırmaz ve {@code null} döner
     *         (bu yüzden dönüş tipi int değil Integer)
     */
    @SchedulerLock(name = NAME, lockAtLeastFor = "PT1M")
    public Integer run() {
        long started = System.nanoTime();
        // created_at UTC duvar saati olarak saklanır; karşılaştırma da aynı biçimde
        LocalDateTime cutoff = LocalDateTime.ofInstant(clock.instant().minus(retention), ZoneOffset.UTC);
        int total = 0;
        int deleted;
        do {
            deleted = jdbcTemplate.update(DELETE_SQL, cutoff, batchSize);
            total += deleted;
        } while (deleted == batchSize);
        log.info("Job bitti: {} deleted={} cutoff={} süre={}ms", NAME, total, cutoff,
                (System.nanoTime() - started) / 1_000_000);
        return total;
    }
}
