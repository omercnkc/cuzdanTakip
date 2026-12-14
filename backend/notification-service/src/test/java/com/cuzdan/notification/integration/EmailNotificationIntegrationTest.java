package com.cuzdan.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.notification.support.AbstractIntegrationTest;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.internet.MimeMessage;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 6.11 uçtan uca: olay → uygulama içi bildirim → commit → (asenkron) S4 → SMTP. SMTP sunucusu bellekteki GreenMail,
 * auth-service sahte sunucu. Bir e-postanın "gitmediğini" sınamak için ardından bir işaret kullanıcısına (50)
 * e-posta üreten olay gönderilir ve onun gelmesi beklenir.
 * <p>
 * Kontroller tüm posta kutusuna değil ilgili alıcılara bakar: SMTP sunucusu JVM'de tek ve gönderim asenkron, önceki
 * bir testin (başka bir test sınıfının) son e-postası temizlikten hemen sonra gelebilir.
 */
class EmailNotificationIntegrationTest extends AbstractIntegrationTest {

    private static final long SENTINEL_USER = 50L;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void purgeDeadLetters() {
        rabbitAdmin.purgeQueue(ConsumerQueue.NOTIFICATION.deadLetterQueueName(), false);
    }

    @Test
    void uygunTurdekiBildirimE_postaylaDaGider_adresS4ten_turkceKonuVeSelamlama() throws Exception {
        send("budget.threshold.exceeded", Map.of("userId", 1, "budgetId", 5, "categoryName", "Market",
                "period", "2026-12", "limitAmount", "500", "spentAmount", "560", "percent", "112", "alertLevel", 100));

        MimeMessage mail = awaitMail("kullanici1@example.com");
        assertThat(mail.getFrom()[0].toString()).contains("bildirim@cuzdantakip.local");
        assertThat(mail.getSubject()).isEqualTo("Bütçe aşıldı");
        assertThat(body(mail))
                .startsWith("Merhaba Ad1,\r\n\r\n“Market” bütçeni aştın: %112 harcandı (Aralık 2026), "
                        + "560,00 TL / 500,00 TL.")
                .contains("http://localhost:4200/notifications")
                .contains("Profil > Bildirim tercihleri");
        assertThat(count("user_id = 1")).isEqualTo(1);
        assertThat(authService.contactIds()).contains(1L);
    }

    @Test
    void e_postaTercihiKapaliysaYalnizcaUygulamaIci_turKapaliysaHicbiri_gurultuluTurlerE_postaylaGitmez()
            throws Exception {
        jdbc.update("INSERT INTO notification_preferences (user_id, email_enabled, created_at, updated_at) "
                + "VALUES (2, FALSE, NOW(6), NOW(6))");
        jdbc.update("INSERT INTO notification_preferences (user_id, bill_reminders, created_at, updated_at) "
                + "VALUES (3, FALSE, NOW(6), NOW(6))");
        jdbc.update("INSERT INTO notification_preferences (user_id, deactivated_at, created_at, updated_at) "
                + "VALUES (4, NOW(6), NOW(6), NOW(6))");

        for (long user : new long[] {2, 3, 4}) {
            send("bill.due.reminder", Map.of("userId", user, "billId", 4, "name", "Elektrik", "amount", "450",
                    "dueDate", "2026-12-15", "daysLeft", 1));
        }
        // Grup harcaması (payı olan 5'e) ve duyuru (5'e): uygulama içinde kalır
        authService.activeIds(List.of(5L));
        send("group.settlement.created", Map.of("settlementId", 3, "groupId", 7, "groupName", "Ev",
                "fromUserId", 6, "fromName", "Burak", "toUserId", 5, "amount", "150"));
        send("admin.announcement.created", Map.of("announcementId", 1, "title", "Bakım", "message", "Gece"));

        sentinelEmail();
        assertThat(recipients()).doesNotContain("kullanici2@example.com", "kullanici3@example.com",
                "kullanici4@example.com", "kullanici5@example.com");
        assertThat(authService.contactIds()).doesNotContain(2L, 3L, 4L, 5L); // adresleri hiç sorulmadı
        assertThat(count("user_id = 2")).isEqualTo(1); // e-posta kapalı, uygulama içi var
        assertThat(count("user_id IN (3, 4)")).isZero();
        assertThat(count("user_id = 5")).isEqualTo(2);
    }

    @Test
    void kayitsizAdreseDavetE_postasiGider_kayitliyaS4Uzerinden() throws Exception {
        send("group.member.invited", Map.of("invitationId", 11, "groupId", 7, "groupName", "Ev", "inviterId", 1,
                "inviteeEmail", "yeni@example.com"));
        send("group.member.invited", Map.of("invitationId", 12, "groupId", 7, "groupName", "Ev", "inviterId", 1,
                "inviteeEmail", "kullanici2@example.com", "inviteeUserId", 2));

        MimeMessage unregistered = awaitMail("yeni@example.com");
        assertThat(unregistered.getSubject()).isEqualTo("Cüzdan Takip grup daveti");
        assertThat(body(unregistered)).startsWith("Merhaba,\r\n\r\n“Ev” grubuna davet edildin.")
                .contains("http://localhost:4200/register").contains("7 gün");
        MimeMessage registered = awaitMail("kullanici2@example.com");
        assertThat(registered.getSubject()).isEqualTo("Grup daveti");
        assertThat(body(registered)).startsWith("Merhaba Ad2,");
        assertThat(count("1 = 1")).isEqualTo(1); // uygulama içi yalnızca kayıtlıya
    }

    @Test
    void s4HataVerirseE_postaAtlanir_uygulamaIciBildirimKalir_mesajDlqyaDusmez() throws Exception {
        authService.unknown(8);
        send("bill.overdue", Map.of("userId", 8, "billId", 4, "name", "Su", "amount", "80", "dueDate", "2026-12-10"));

        sentinelEmail();
        assertThat(authService.contactIds()).contains(8L); // soruldu, 404 aldı
        assertThat(recipients()).doesNotContain("kullanici8@example.com");
        assertThat(count("user_id = 8")).isEqualTo(1);
        assertThat(rabbitAdmin.getQueueProperties(ConsumerQueue.NOTIFICATION.deadLetterQueueName())
                .get(RabbitAdmin.QUEUE_MESSAGE_COUNT)).isEqualTo(0L);
    }

    // ---------- yardımcılar ----------

    /** İşaret kullanıcısına aylık özet (e-postası açık) gönderir ve e-postasının gelmesini bekler. */
    private void sentinelEmail() throws InterruptedException {
        send("monthly.summary.ready", Map.of("userId", SENTINEL_USER, "period", "2026-11", "totalIncome", "0",
                "totalExpense", "0", "net", "0", "transactionCount", 0));
        awaitMail("kullanici" + SENTINEL_USER + "@example.com");
        Thread.sleep(300); // asenkron havuzda paralel giden başka bir e-posta varsa o da gelsin
    }

    private MimeMessage awaitMail(String address) throws InterruptedException {
        await(() -> recipients().contains(address));
        return byRecipient(address);
    }

    private List<String> recipients() {
        return Arrays.stream(smtp.getReceivedMessages()).map(m -> {
            try {
                return m.getRecipients(RecipientType.TO)[0].toString();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).toList();
    }

    private MimeMessage byRecipient(String address) {
        return Arrays.stream(smtp.getReceivedMessages()).filter(m -> {
            try {
                return m.getRecipients(RecipientType.TO)[0].toString().equals(address);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }).findFirst().orElseThrow();
    }

    /** Gövde quoted-printable/base64 kodlamasından çözülmüş halde. */
    private static String body(MimeMessage mail) throws Exception {
        return ((String) mail.getContent()).strip();
    }

    private long count(String where) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE " + where, Long.class);
    }
}
