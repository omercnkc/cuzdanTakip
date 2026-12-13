package com.cuzdan.notification.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.notification.support.AbstractIntegrationTest;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 6.9: gerçek MySQL ve Redis (ShedLock kilidi) ile. Parça boyutu testte 2: 5 silinecek satır 3 DELETE'e bölünür.
 * Zamanlar UTC_TIMESTAMP'e göre yazılır, created_at'in saklandığı biçimle aynı.
 */
class NotificationCleanupJobIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private NotificationCleanupJob job;

    @Test
    void yalnizcaDoksanGundenEskiOkunmuslarSilinir_okunmamislarVeYenilerKalir() {
        for (int i = 0; i < 5; i++) {
            insert(1, true, 91 + i, "eski-okunmus");
        }
        insert(2, true, 91, "eski-okunmus");
        insert(1, true, 89, "yeni-okunmus");
        insert(1, false, 200, "eski-okunmamis");
        insert(1, false, 1, "yeni-okunmamis");

        assertThat(job.run()).isEqualTo(6);

        assertThat(jdbc.queryForList("SELECT title FROM notifications ORDER BY id", String.class))
                .containsExactly("yeni-okunmus", "eski-okunmamis", "yeni-okunmamis");
    }

    @Test
    void silinecekYoksaSifir_kilitVarkenIkinciCalismaAtlanir() {
        insert(1, true, 10, "yeni-okunmus");

        assertThat(job.run()).isZero();
        // lockAtLeastFor=PT1M: aynı dakika içinde (ya da diğer kopya çalışırken) ShedLock metodu çalıştırmaz
        insert(1, true, 120, "eski-okunmus");
        assertThat(job.run()).isNull();
        assertThat(redis.keys("job-lock:notification:*"))
                .isEqualTo(Set.of("job-lock:notification:" + NotificationCleanupJob.NAME));
        assertThat(jdbc.queryForList("SELECT title FROM notifications ORDER BY id", String.class))
                .isEqualTo(List.of("yeni-okunmus", "eski-okunmus"));
    }

    private void insert(long userId, boolean read, int daysAgo, String title) {
        jdbc.update("INSERT INTO notifications (user_id, type, title, message, is_read, read_at, created_at) "
                        + "VALUES (?, 'SYSTEM', ?, 'Metin', ?, IF(?, UTC_TIMESTAMP(6), NULL), "
                        + "DATE_SUB(UTC_TIMESTAMP(6), INTERVAL ? DAY))",
                userId, title, read, read, daysAgo);
    }
}
