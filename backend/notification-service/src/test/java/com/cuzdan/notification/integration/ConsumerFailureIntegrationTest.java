package com.cuzdan.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;

import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.common.messaging.MessagingConstants;
import com.cuzdan.notification.service.NotificationDispatcher;
import com.cuzdan.notification.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 6.10 hata senaryosu: tüketicinin iş mantığında bilerek hata üretilir. {@link NotificationDispatcher} gerçek
 * bean'in casusu (spy): {@code userRegistered} önce gerçekten çalışır (tercih satırı + hoş geldin bildirimi yazılır),
 * sonra istisna fırlatır. Beklenen: yazılanlar her denemede geri alınır, toplam 3 deneme (aralar ~1 sn, ~2 sn),
 * sonra mesaj notification.dlq'ya düşer. Hata giderilip mesaj DLQ'dan geri gönderilince bir kez işlenir; aynı olay
 * tekrar gelirse yine bir kez.
 * <p>
 * Spy bean context'i değiştirdiği için bu sınıf kendi Spring context'inde (ve konteynerlerinde) çalışır.
 */
class ConsumerFailureIntegrationTest extends AbstractIntegrationTest {

    private static final long FAULTY_USER = 666L;
    private static final String DLQ = ConsumerQueue.NOTIFICATION.deadLetterQueueName();

    @MockitoSpyBean
    private NotificationDispatcher dispatcher;
    @Autowired
    private RabbitAdmin rabbitAdmin;

    private final List<Long> attemptNanos = new CopyOnWriteArrayList<>();

    @BeforeEach
    void injectFault() {
        rabbitAdmin.purgeQueue(DLQ, false);
        doAnswer(invocation -> {
            attemptNanos.add(System.nanoTime());
            invocation.callRealMethod(); // yarım iş: tercih + bildirim yazıldı, işlem henüz commit edilmedi
            throw new IllegalStateException("6.10: bilerek üretilen hata");
        }).when(dispatcher).userRegistered(eq(FAULTY_USER), any());
    }

    @Test
    void hataUcDenemedenSonraDlqyaDuser_yarimYazilanlarGeriAlinir_duzeltilipGeriGonderilinceBirKezIslenir()
            throws Exception {
        UUID eventId = UUID.randomUUID();
        send("user.registered", Map.of("userId", FAULTY_USER, "firstName", "Hata"), eventId);

        await(() -> messageCount(DLQ) == 1);

        // 3 deneme, aralarda üstel bekleme (1 sn → 2 sn)
        assertThat(attemptNanos).hasSize(3);
        assertThat(gap(0)).isBetween(Duration.ofMillis(900), Duration.ofMillis(1900));
        assertThat(gap(1)).isBetween(Duration.ofMillis(1800), Duration.ofMillis(3500));
        // Hiçbir denemeden iz kalmadı: processed_events, tercih ve bildirim aynı işlemde geri alındı
        assertNothingFor(eventId);

        // DLQ'daki mesaj aslının aynısı; broker x-death başlığına nereden ve neden düştüğünü yazar
        Message dead = rabbitTemplate.receive(DLQ, 5000);
        assertThat(dead).isNotNull();
        assertThat(dead.getMessageProperties().getType()).isEqualTo("user.registered");
        assertThat(dead.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        @SuppressWarnings("unchecked")
        Map<String, Object> death = ((List<Map<String, Object>>) dead.getMessageProperties()
                .getHeader("x-death")).getFirst();
        assertThat(death).containsEntry("queue", ConsumerQueue.Names.NOTIFICATION).containsEntry("reason", "rejected");

        // Hata giderildi (hata kodu düzeltilip yeniden dağıtılmış gibi), mesaj elle kuyruğa geri gönderilir
        doCallRealMethod().when(dispatcher).userRegistered(eq(FAULTY_USER), any());
        rabbitTemplate.send(MessagingConstants.EVENTS_EXCHANGE, "user.registered", dead);

        await(() -> count("notifications") == 1);
        assertThat(count("notification_preferences")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events WHERE event_id = ?", Long.class,
                eventId.toString())).isEqualTo(1);

        // Aynı olay bir kez daha gelir (yeniden teslim / üretici tekrarı): iş tekrarlanmaz
        rabbitTemplate.send(MessagingConstants.EVENTS_EXCHANGE, "user.registered", dead);
        sentinel();
        assertThat(count("notifications WHERE user_id = " + FAULTY_USER)).isEqualTo(1);
        assertThat(messageCount(DLQ)).isZero();
        assertThat(attemptNanos).hasSize(3); // düzeltmeden sonra hatalı yol bir daha çağrılmadı
    }

    @Test
    void hataYalnizcaIlgiliMesajiEtkiler_sonrakiMesajlarIslenmeyeDevamEder() throws Exception {
        UUID faulty = UUID.randomUUID();
        send("user.registered", Map.of("userId", FAULTY_USER, "firstName", "Hata"), faulty);
        send("user.registered", Map.of("userId", 7, "firstName", "Ayşe"));

        await(() -> messageCount(DLQ) == 1 && count("notifications WHERE user_id = 7") == 1);
        assertNothingFor(faulty);
        assertThat(count("notification_preferences WHERE user_id = 7")).isEqualTo(1);
    }

    // ---------- yardımcılar ----------

    private Duration gap(int i) {
        return Duration.ofNanos(attemptNanos.get(i + 1) - attemptNanos.get(i));
    }

    private void assertNothingFor(UUID eventId) {
        assertThat(count("notifications WHERE user_id = " + FAULTY_USER)).isZero();
        assertThat(count("notification_preferences WHERE user_id = " + FAULTY_USER)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events WHERE event_id = ?", Long.class,
                eventId.toString())).isZero();
    }

    /** Kapatılamayan bir bildirim üretir ve işlenmesini bekler: kuyruk sıralı, öncekiler de işlenmiştir. */
    private void sentinel() throws InterruptedException {
        send("monthly.summary.ready", Map.of("userId", 99, "period", "2026-11", "totalIncome", "0",
                "totalExpense", "0", "net", "0", "transactionCount", 0));
        await(() -> count("notifications WHERE user_id = 99") == 1);
    }

    private long count(String tableAndWhere) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + tableAndWhere, Long.class);
    }

    private long messageCount(String queue) {
        Object count = rabbitAdmin.getQueueProperties(queue).get(RabbitAdmin.QUEUE_MESSAGE_COUNT);
        return count == null ? 0 : ((Number) count).longValue();
    }
}
