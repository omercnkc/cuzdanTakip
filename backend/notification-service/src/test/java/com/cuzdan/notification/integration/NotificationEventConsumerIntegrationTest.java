package com.cuzdan.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.notification.support.AbstractIntegrationTest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 6.6 uçtan uca: olay exchange'e üreticinin biçiminde gider → notification.queue → şablon → tercih kontrolü →
 * notifications tablosu. Bir şeyin "olmadığını" sınamak için ardından bir işaret olayı (sentinel) gönderilir: kuyruk
 * tek tüketicili ve sıralı olduğu için işaret işlendiğinde önceki olay da işlenmiş demektir.
 */
class NotificationEventConsumerIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;
    private static final long SENTINEL_USER = 99L;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void purgeDeadLetters() {
        rabbitAdmin.purgeQueue(ConsumerQueue.NOTIFICATION.deadLetterQueueName(), false);
    }

    @Test
    void kayitVarsayilanTercihleriAcarVeHosGeldinBildirimiUretir_ayniOlayIkinciKezIslenmez() throws Exception {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = Map.of("userId", A, "email", "a@example.com", "firstName", "Ayşe",
                "lastName", "Yılmaz");
        send("user.registered", payload, eventId);
        send("user.registered", payload, eventId); // yeniden teslim

        await(() -> count("user_id = " + A) == 1);
        assertThat(jdbc.queryForMap("SELECT email_enabled, budget_alerts, subscription_reminders, bill_reminders, "
                + "group_updates, debt_reminders, deactivated_at FROM notification_preferences WHERE user_id = ?", A))
                .containsEntry("email_enabled", true).containsEntry("budget_alerts", true)
                .containsEntry("subscription_reminders", true).containsEntry("bill_reminders", true)
                .containsEntry("group_updates", true).containsEntry("debt_reminders", true)
                .containsEntry("deactivated_at", null);
        assertThat(only(A)).containsEntry("type", "SYSTEM")
                .containsEntry("title", "Cüzdan Takip'e hoş geldin, Ayşe!")
                .containsEntry("is_read", false).containsEntry("ref_type", null);

        sentinel();
        assertThat(count("user_id = " + A)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events WHERE event_id = ?", Long.class,
                eventId.toString())).isEqualTo(1);
    }

    @Test
    void harcamaBildirimiPayiOlanlaraGider_ekleyenTercihiKapaliVeHesabiKapaliAlmaz() throws Exception {
        jdbc.update("INSERT INTO notification_preferences (user_id, group_updates, created_at, updated_at) "
                + "VALUES (?, FALSE, NOW(6), NOW(6))", C);
        send("user.deactivated", Map.of("userId", D));

        // A ekledi ve ödedi; B, C, D'nin payı var
        Map<String, Object> expense = new LinkedHashMap<>();
        expense.put("expenseId", 10);
        expense.put("groupId", 7);
        expense.put("groupName", "Ev");
        expense.put("actorId", A);
        expense.put("actorName", "Ayşe Yılmaz");
        expense.put("paidByUserId", A);
        expense.put("amount", "1234.50");
        expense.put("currency", "TRY");
        expense.put("description", "Market");
        expense.put("category", "FOOD");
        expense.put("expenseDate", "2026-12-10");
        expense.put("shares", List.of(share(A, "308.62"), share(B, "308.63"), share(C, "308.63"), share(D, "308.62")));
        send("group.expense.created", expense);

        await(() -> count("user_id = " + B) == 1);
        sentinel();
        assertThat(only(B)).containsEntry("type", "GROUP_EXPENSE").containsEntry("title", "Yeni grup harcaması")
                .containsEntry("message", "Ayşe Yılmaz, “Ev” grubunda 1.234,50 TL tutarındaki “Market” harcamasını "
                        + "ekledi. Senin payın: 308,63 TL.")
                .containsEntry("ref_type", "GROUP").containsEntry("ref_id", 7L);
        assertThat(count("user_id IN (" + A + ", " + C + ", " + D + ")")).isZero();
        assertThat(jdbc.queryForObject("SELECT deactivated_at IS NOT NULL FROM notification_preferences "
                + "WHERE user_id = ?", Boolean.class, D)).isTrue();
    }

    @Test
    void hesabiKapananKullaniciyaKapatilamayanBildirimlerDeUretilmez() throws Exception {
        send("user.registered", Map.of("userId", A, "firstName", "Ayşe"));
        await(() -> count("user_id = " + A) == 1);

        send("user.deactivated", Map.of("userId", A));
        send("monthly.summary.ready", Map.of("userId", A, "period", "2026-11", "totalIncome", "1000",
                "totalExpense", "400", "net", "600", "transactionCount", 12));
        send("budget.threshold.exceeded", Map.of("userId", A, "budgetId", 5, "categoryName", "Market",
                "period", "2026-12", "limitAmount", "500", "spentAmount", "425", "percent", "85", "alertLevel", 80));

        sentinel();
        assertThat(count("user_id = " + A)).isEqualTo(1); // yalnızca hoş geldin
    }

    @Test
    void borcKapatmaAlacakliyaSonucBorcluyaGider() throws Exception {
        send("group.settlement.created", Map.of("settlementId", 3, "groupId", 7, "groupName", "Ev",
                "fromUserId", B, "fromName", "Burak Kaya", "toUserId", A, "amount", "150", "note", "nakit"));
        send("group.settlement.rejected", Map.of("settlementId", 3, "groupId", 7, "groupName", "Ev",
                "fromUserId", B, "toUserId", A, "toName", "Ayşe Yılmaz", "amount", "150", "confirmed", false));

        await(() -> count("user_id = " + B) == 1);
        assertThat(only(A)).containsEntry("type", "SETTLEMENT").containsEntry("title", "Ödeme onayın bekleniyor")
                .containsEntry("message", "Burak Kaya, “Ev” grubunda sana 150,00 TL ödediğini bildirdi. "
                        + "Ödemeyi aldıysan onayla, almadıysan reddet.");
        assertThat(only(B)).containsEntry("title", "Ödemen reddedildi");
    }

    @Test
    void uyelikOlaylari_kayitsizDaveteBildirimYok_katilmaDigerUyelere_cikarilanaAyrica() throws Exception {
        send("group.member.invited", Map.of("invitationId", 11, "groupId", 7, "groupName", "Ev", "inviterId", A,
                "inviteeEmail", "yeni@example.com"));
        send("group.member.invited", Map.of("invitationId", 12, "groupId", 7, "groupName", "Ev", "inviterId", A,
                "inviteeEmail", "b@example.com", "inviteeUserId", B));
        send("group.member.joined", Map.of("groupId", 7, "groupName", "Ev", "userId", B, "displayName", "Burak Kaya",
                "via", "INVITATION", "memberIds", List.of(A, C)));
        send("group.member.left", Map.of("groupId", 7, "groupName", "Ev", "userId", B, "displayName", "Burak Kaya",
                "removedBy", A, "reason", "REMOVED", "memberIds", List.of(A, C)));

        await(() -> count("1 = 1") == 6);
        sentinel();
        assertThat(jdbc.queryForList("SELECT user_id, type, ref_type, ref_id, message FROM notifications "
                + "WHERE user_id <> ? ORDER BY id", SENTINEL_USER))
                .extracting(r -> r.get("user_id") + "|" + r.get("type") + "|" + r.get("ref_type") + "|"
                        + r.get("ref_id") + "|" + r.get("message"))
                .containsExactly(
                        B + "|GROUP_INVITE|GROUP_INVITATION|12|“Ev” grubuna davet edildin. Davetler sayfasından "
                                + "kabul edebilir ya da reddedebilirsin.",
                        A + "|GROUP_MEMBER|GROUP|7|Burak Kaya, “Ev” grubuna katıldı.",
                        C + "|GROUP_MEMBER|GROUP|7|Burak Kaya, “Ev” grubuna katıldı.",
                        A + "|GROUP_MEMBER|GROUP|7|Burak Kaya “Ev” grubundan çıkarıldı.",
                        C + "|GROUP_MEMBER|GROUP|7|Burak Kaya “Ev” grubundan çıkarıldı.",
                        B + "|GROUP_MEMBER|null|null|“Ev” grubundan çıkarıldın. Geçmiş harcamalardaki payların "
                                + "kişisel giderlerinde kalmaya devam eder.");
    }

    @Test
    void butceAbonelikFaturaVeOzetOlaylariTercihlereGoreUretilir() throws Exception {
        jdbc.update("INSERT INTO notification_preferences (user_id, bill_reminders, created_at, updated_at) "
                + "VALUES (?, FALSE, NOW(6), NOW(6))", A);

        send("budget.threshold.exceeded", Map.of("userId", A, "budgetId", 5, "categoryId", 2,
                "categoryName", "Market", "period", "2026-12", "limitAmount", "500", "spentAmount", "560",
                "percent", "112", "alertLevel", 100));
        send("subscription.reminder", Map.of("userId", A, "subscriptionId", 8, "name", "Spotify",
                "amount", "59.99", "currency", "TRY", "billingDate", "2026-12-16", "daysLeft", 3));
        send("bill.due.reminder", Map.of("userId", A, "billId", 4, "name", "Elektrik", "amount", "450",
                "dueDate", "2026-12-14", "daysLeft", 1)); // bill_reminders kapalı
        send("monthly.summary.ready", Map.of("userId", A, "period", "2026-11", "totalIncome", "30000",
                "totalExpense", "18250.5", "net", "11749.5", "transactionCount", 42));

        await(() -> count("user_id = " + A) == 3);
        sentinel();
        assertThat(jdbc.queryForList("SELECT type, title, message, ref_type, ref_id FROM notifications "
                + "WHERE user_id = ? ORDER BY id", A))
                .extracting(r -> r.get("type") + "|" + r.get("title") + "|" + r.get("message") + "|"
                        + r.get("ref_type") + "|" + r.get("ref_id"))
                .containsExactly(
                        "BUDGET_ALERT|Bütçe aşıldı|“Market” bütçeni aştın: %112 harcandı (Aralık 2026), "
                                + "560,00 TL / 500,00 TL.|BUDGET|5",
                        "SUBSCRIPTION|Abonelik yenileniyor|“Spotify” aboneliğin 3 gün sonra (16.12.2026) "
                                + "yenilenecek (59,99 TL).|SUBSCRIPTION|8",
                        "MONTHLY_SUMMARY|Kasım 2026 özetin hazır|Kasım 2026 ayında 30.000,00 TL gelir, 18.250,50 TL "
                                + "gider; net 11.749,50 TL (42 işlem).|null|null");
    }

    @Test
    void duyuruOlayi6_7yeKadarAtlanir_bozukMesajDlqyaDuser() throws Exception {
        send("admin.announcement.created", Map.of("announcementId", 1, "title", "Bakım"));
        // userId sayı değil: dönüştürme hatası → 3 deneme → notification.dlq
        send("group.settlement.created", Map.of("settlementId", 3, "groupId", 7, "groupName", "Ev",
                "fromUserId", "bozuk", "toUserId", A, "amount", "150"));

        String dlq = ConsumerQueue.NOTIFICATION.deadLetterQueueName();
        await(() -> messageCount(dlq) == 1);
        sentinel();
        assertThat(count("user_id <> " + SENTINEL_USER)).isZero();
        assertThat(rabbitTemplate.receive(dlq).getMessageProperties().getType())
                .isEqualTo("group.settlement.created");
        assertThat(messageCount(dlq)).isZero(); // duyuru DLQ'ya düşmedi
    }

    // ---------- yardımcılar ----------

    /** Kapatılamayan bir bildirim üretir ve işlenmesini bekler: öncesindeki her olay da işlenmiştir. */
    private void sentinel() throws InterruptedException {
        long before = count("user_id = " + SENTINEL_USER);
        send("monthly.summary.ready", Map.of("userId", SENTINEL_USER, "period", "2026-11", "totalIncome", "0",
                "totalExpense", "0", "net", "0", "transactionCount", 0));
        await(() -> count("user_id = " + SENTINEL_USER) == before + 1);
    }

    private long count(String where) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE " + where, Long.class);
    }

    private Map<String, Object> only(long userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT type, title, message, ref_type, ref_id, is_read "
                + "FROM notifications WHERE user_id = ?", userId);
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private long messageCount(String queue) {
        Object count = rabbitAdmin.getQueueProperties(queue).get(RabbitAdmin.QUEUE_MESSAGE_COUNT);
        return count == null ? 0 : ((Number) count).longValue();
    }

    private static Map<String, Object> share(long userId, String amount) {
        return Map.of("userId", userId, "amount", amount);
    }
}
