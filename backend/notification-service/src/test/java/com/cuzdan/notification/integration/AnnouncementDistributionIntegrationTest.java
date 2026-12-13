package com.cuzdan.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.notification.support.AbstractIntegrationTest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 6.7 uçtan uca: {@code admin.announcement.created} → Feign S5 (sahte auth-service) → aktif kullanıcılara toplu
 * SYSTEM bildirimi. auth-service yanıt vermezse mesaj 3 kez denenir ve DLQ'ya düşer, yarım dağıtım kalmaz.
 */
class AnnouncementDistributionIntegrationTest extends AbstractIntegrationTest {

    private static final long SENTINEL_USER = 99L;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void purgeDeadLetters() {
        rabbitAdmin.purgeQueue(ConsumerQueue.NOTIFICATION.deadLetterQueueName(), false);
    }

    @Test
    void duyuruAktifKullanicilaraGider_hesabiKapaliAlmaz_tercihlerEtkilemez_ikinciTeslimdeTekrarlanmaz()
            throws Exception {
        authService.activeIds(List.of(1L, 2L, 3L, 4L));
        // 3 bütün bildirimlerini kapatmış: SYSTEM kapatılamaz, yine alır. 4'ün hesabı bu serviste kapalı görünüyor
        jdbc.update("INSERT INTO notification_preferences (user_id, budget_alerts, subscription_reminders, "
                + "bill_reminders, group_updates, debt_reminders, created_at, updated_at) "
                + "VALUES (3, FALSE, FALSE, FALSE, FALSE, FALSE, NOW(6), NOW(6))");
        jdbc.update("INSERT INTO notification_preferences (user_id, deactivated_at, created_at, updated_at) "
                + "VALUES (4, NOW(6), NOW(6), NOW(6))");

        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = Map.of("announcementId", 5, "title", "  Planlı bakım  ",
                "message", "14 Aralık 02:00-03:00 arasında uygulamaya erişilemeyecek.", "createdBy", 1);
        send("admin.announcement.created", payload, eventId);

        await(() -> count("1 = 1") == 3);
        assertThat(jdbc.queryForList("SELECT user_id, type, title, message, ref_type, ref_id, is_read, read_at "
                + "FROM notifications ORDER BY user_id"))
                .extracting(r -> r.get("user_id") + "|" + r.get("type") + "|" + r.get("title") + "|"
                        + r.get("message") + "|" + r.get("ref_type") + "|" + r.get("ref_id") + "|"
                        + r.get("is_read") + "|" + r.get("read_at"))
                .containsExactly(
                        "1|SYSTEM|Planlı bakım|14 Aralık 02:00-03:00 arasında uygulamaya erişilemeyecek.|null|null|false|null",
                        "2|SYSTEM|Planlı bakım|14 Aralık 02:00-03:00 arasında uygulamaya erişilemeyecek.|null|null|false|null",
                        "3|SYSTEM|Planlı bakım|14 Aralık 02:00-03:00 arasında uygulamaya erişilemeyecek.|null|null|false|null");
        // Servisler arası başlıklar common-lib interceptor'ından
        assertThat(authService.lastHeaders()).containsEntry("x-internal-api-key", "test-internal-key")
                .containsEntry("x-correlation-id", CORRELATION_ID);
        // created_at UTC duvar saati olarak yazıldı (JVM saat dilimine göre kaymadı)
        assertThat(jdbc.queryForObject("SELECT MAX(ABS(TIMESTAMPDIFF(SECOND, created_at, UTC_TIMESTAMP(6)))) "
                + "FROM notifications", Long.class)).isLessThan(60);

        send("admin.announcement.created", payload, eventId); // yeniden teslim
        sentinel();
        assertThat(count("user_id <> " + SENTINEL_USER)).isEqualTo(3);
    }

    @Test
    void cokSayidaKullaniciyaParcalarHalindeEklenir() throws Exception {
        List<Long> ids = LongStream.rangeClosed(1, 1234).boxed().toList(); // 500'lük 3 batch
        authService.activeIds(ids);

        send("admin.announcement.created", Map.of("announcementId", 6, "title", "Yeni özellik",
                "message", "Artık abonelikler takip edilebiliyor."));

        await(() -> count("1 = 1") == 1234);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT user_id) FROM notifications", Long.class))
                .isEqualTo(1234);
    }

    @Test
    void authServiceYanitVermezseUcDenemedenSonraDlqyaDuser_bildirimUretilmez() throws Exception {
        authService.activeIds(List.of(1L, 2L));
        authService.failWith(503);

        send("admin.announcement.created", Map.of("announcementId", 7, "title", "Bakım", "message", "..."));

        String dlq = ConsumerQueue.NOTIFICATION.deadLetterQueueName();
        await(() -> messageCount(dlq) == 1);
        assertThat(authService.hits()).isEqualTo(3);
        assertThat(rabbitTemplate.receive(dlq).getMessageProperties().getType())
                .isEqualTo("admin.announcement.created");
        assertThat(count("1 = 1")).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events", Long.class)).isZero();
    }

    // ---------- yardımcılar ----------

    /** Kapatılamayan bir bildirim üretir ve işlenmesini bekler: öncesindeki her olay da işlenmiştir. */
    private void sentinel() throws InterruptedException {
        send("monthly.summary.ready", Map.of("userId", SENTINEL_USER, "period", "2026-11", "totalIncome", "0",
                "totalExpense", "0", "net", "0", "transactionCount", 0));
        await(() -> count("user_id = " + SENTINEL_USER) == 1);
    }

    private long count(String where) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE " + where, Long.class);
    }

    private long messageCount(String queue) {
        Object count = rabbitAdmin.getQueueProperties(queue).get(RabbitAdmin.QUEUE_MESSAGE_COUNT);
        return count == null ? 0 : ((Number) count).longValue();
    }
}
