package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.RabbitEventProbe;
import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.common.messaging.MessagingConstants;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * 6.4 uçtan uca: group-service'in yerine test, gerçek RabbitMQ'ya (Testcontainers) {@code group.expense.*}
 * olayları gönderir; budget-service'in tüketicisi payları kişisel gider olarak yansıtır. A (101) ödeyen,
 * B (102) ve C (103) katılımcı.
 */
class GroupExpenseMirrorIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 101L;
    private static final long B = 102L;
    private static final long C = 103L;
    private static final long EXPENSE = 5001L;

    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private RabbitAdmin rabbitAdmin;

    @BeforeEach
    void queueIsEmpty() {
        rabbitAdmin.purgeQueue(ConsumerQueue.BUDGET_GROUP_EXPENSE.deadLetterQueueName(), false);
    }

    @Test
    void createdEventWritesOneNonEditableExpensePerParticipant() throws Exception {
        send("group.expense.created", created("2026-12-05", share(A, "40.00"), share(B, "30.00"), share(C, "30.00")));

        await(() -> rows("deleted_at IS NULL") == 3);
        assertThat(jdbc.queryForList("""
                SELECT t.user_id, t.amount, t.type, t.source, t.source_ref_id, t.source_version, c.code, t.description,
                       t.transaction_date
                FROM transactions t JOIN categories c ON c.id = t.category_id ORDER BY t.user_id"""))
                .extracting(r -> r.get("user_id") + "|" + r.get("amount") + "|" + r.get("type") + "|" + r.get("source")
                        + "|" + r.get("source_ref_id") + "|" + r.get("source_version") + "|" + r.get("code") + "|"
                        + r.get("description") + "|" + r.get("transaction_date"))
                .containsExactly(
                        "101|40.00|EXPENSE|GROUP|5001|0|GROUP_EXPENSE|Ev: Market|2026-12-05",
                        "102|30.00|EXPENSE|GROUP|5001|0|GROUP_EXPENSE|Ev: Market|2026-12-05",
                        "103|30.00|EXPENSE|GROUP|5001|0|GROUP_EXPENSE|Ev: Market|2026-12-05");

        // Kullanıcı listesinde görünür ama düzenlenemez / silinemez
        long id = jdbc.queryForObject("SELECT id FROM transactions WHERE user_id = ?", Long.class, B);
        mvc.perform(get("/api/transactions/" + id).header("Authorization", bearer(B)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.editable").value(false))
                .andExpect(jsonPath("$.category.name").value("Grup Harcaması"));
        mvc.perform(put("/api/transactions/" + id).header("Authorization", bearer(B))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"type":"EXPENSE","categoryId":%d,"amount":"1.00","transactionDate":"2026-12-05"}"""
                                .formatted(GROCERY)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("TRANSACTION_NOT_EDITABLE"));
        mvc.perform(delete("/api/transactions/" + id).header("Authorization", bearer(B)))
                .andExpect(status().isConflict());
    }

    @Test
    void sameEventTwiceIsAppliedOnce() throws Exception {
        UUID eventId = UUID.randomUUID();
        Map<String, Object> payload = created("2026-12-05", share(A, "50.00"), share(B, "50.00"));
        send("group.expense.created", payload, eventId);
        send("group.expense.created", payload, eventId);
        // İkinci kopya da işlenip atlansın diye, arkasından gelen bir olayın işlendiğini bekle
        send("group.expense.updated", updated(1, "2026-12-05", share(A, "60.00"), share(B, "40.00")));

        await(() -> amountOf(A).equals("60.00"));
        assertThat(rows("1 = 1")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class)).isEqualTo(2);
    }

    @Test
    void updateSyncsSharesAndOlderOrDuplicateVersionsAreIgnored() throws Exception {
        send("group.expense.created", created("2026-12-05", share(A, "40.00"), share(B, "30.00"), share(C, "30.00")));
        await(() -> rows("deleted_at IS NULL") == 3);
        long cRow = jdbc.queryForObject("SELECT id FROM transactions WHERE user_id = ?", Long.class, C);

        // v1: C çıkarıldı, tutar ve tarih değişti
        send("group.expense.updated", updated(1, "2026-11-28", share(A, "70.00"), share(B, "50.00")));
        await(() -> amountOf(A).equals("70.00"));
        assertThat(amountOf(B)).isEqualTo("50.00");
        assertThat(jdbc.queryForObject("SELECT transaction_date FROM transactions WHERE user_id = ?", String.class, B))
                .isEqualTo("2026-11-28");
        assertThat(rows("user_id = " + C + " AND deleted_at IS NOT NULL")).isEqualTo(1);

        // Eski sürümler (farklı eventId ile yeniden gelen created ve v1) hiçbir şeyi değiştirmez
        send("group.expense.created", created("2026-12-05", share(A, "1.00"), share(C, "1.00")));
        send("group.expense.updated", updated(1, "2026-12-01", share(A, "2.00")));
        // v2: C geri döndü → aynı satır geri gelir (yeni satır değil)
        send("group.expense.updated", updated(2, "2026-11-28", share(A, "60.00"), share(B, "30.00"),
                share(C, "30.00")));
        await(() -> rows("user_id = " + C + " AND deleted_at IS NULL") == 1);
        assertThat(amountOf(A)).isEqualTo("60.00");
        assertThat(jdbc.queryForObject("SELECT id FROM transactions WHERE user_id = ?", Long.class, C)).isEqualTo(cRow);
        assertThat(rows("1 = 1")).isEqualTo(3);
        assertThat(jdbc.queryForList("SELECT DISTINCT source_version FROM transactions", Long.class))
                .containsExactly(2L);
    }

    @Test
    void deleteRemovesAllMirrorsAndALateUpdateCannotBringThemBack() throws Exception {
        send("group.expense.created", created("2026-12-05", share(A, "50.00"), share(B, "50.00")));
        await(() -> rows("deleted_at IS NULL") == 2);

        send("group.expense.deleted", Map.of("expenseId", EXPENSE, "groupId", 7, "groupName", "Ev",
                "participantIds", List.of(A, B)));
        await(() -> rows("deleted_at IS NULL") == 0);
        // Sıra bozulup geç gelen güncelleme
        send("group.expense.updated", updated(5, "2026-12-05", share(A, "80.00"), share(B, "20.00")));
        send("group.expense.created", created("2026-12-06", share(A, "9.00")));   // sıra işareti
        await(() -> jdbc.queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class) == 4);

        assertThat(rows("deleted_at IS NULL")).isZero();
        mvc.perform(get("/api/transactions").header("Authorization", bearer(A)))
                .andExpect(jsonPath("$.page.content").isEmpty());
    }

    @Test
    void groupShareCountsTowardBudgetAndTriggersThresholdEvent() throws Exception {
        mvc.perform(post("/api/budgets").header("Authorization", bearer(B)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"period\":\"2026-12\",\"limitAmount\":\"100\"}")).andExpect(status().isCreated());

        try (RabbitEventProbe probe = RabbitEventProbe.listen(rabbitAdmin, rabbitTemplate, "budget.#")) {
            send("group.expense.created", created("2026-12-05", share(A, "20.00"), share(B, "85.00")));

            RabbitEventProbe.Received alert = probe.next(Duration.ofSeconds(15));
            assertThat(alert).isNotNull();
            assertThat(alert.envelope().eventType()).isEqualTo("budget.threshold.exceeded");
            assertThat(alert.envelope().payload()).containsEntry("userId", (int) B).containsEntry("alertLevel", 80);
            // Tüketicinin yayınladığı olay, tetikleyen mesajın correlation id'sini taşır
            assertThat(alert.envelope().correlationId()).isEqualTo("corr-mirror-0001");
        }
        mvc.perform(get("/api/budgets/status?period=2026-12").header("Authorization", bearer(B)))
                .andExpect(jsonPath("$[0].spent").value(85.0));
    }

    @Test
    void zeroShareGetsNoExpense_repeatedUserIsSummed_andLongTextIsTruncated() throws Exception {
        // group-service 255 karakterlik açıklamaya 100 karakterlik grup adını ekleyebilir: kolon 255
        String groupName = "G".repeat(100);
        String description = "D".repeat(255);
        Map<String, Object> payload = new java.util.HashMap<>(created("2026-12-05",
                share(A, "70.00"), share(B, "0.00"), share(C, "20.00"), share(C, "10.00")));
        payload.put("groupName", groupName);
        payload.put("description", description);

        send("group.expense.created", payload);

        await(() -> rows("deleted_at IS NULL") == 2);
        assertThat(amountOf(A)).isEqualTo("70.00");
        assertThat(amountOf(B)).as("payı 0 olanın gideri olmaz").isEmpty();
        assertThat(amountOf(C)).as("aynı kişinin payları toplanır").isEqualTo("30.00");
        String stored = jdbc.queryForObject("SELECT description FROM transactions WHERE user_id = ?", String.class, A);
        assertThat(stored).hasSize(255).startsWith(groupName + ": D").endsWith("…");
        assertThat(rabbitAdmin.getQueueInfo(ConsumerQueue.BUDGET_GROUP_EXPENSE.deadLetterQueueName())
                .getMessageCount()).as("DLQ'ya düşmemeli").isZero();
    }

    @Test
    void unreadableMessageGoesStraightToDlq() throws Exception {
        MessageProperties props = new MessageProperties();
        props.setType("group.expense.created");
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        rabbitTemplate.send(MessagingConstants.EVENTS_EXCHANGE, "group.expense.created",
                new Message("{bozuk json".getBytes(), props));

        String dlq = ConsumerQueue.BUDGET_GROUP_EXPENSE.deadLetterQueueName();
        await(() -> rabbitAdmin.getQueueInfo(dlq).getMessageCount() == 1);
        assertThat(rows("1 = 1")).isZero();
        rabbitAdmin.purgeQueue(dlq, false);
    }

    // ---- yardımcılar ----

    private void send(String type, Map<String, Object> payload) {
        send(type, payload, UUID.randomUUID());
    }

    private void send(String type, Map<String, Object> payload, UUID eventId) {
        EventEnvelope<Map<String, Object>> envelope = new EventEnvelope<>(eventId, type, Instant.now(),
                "group-service", "corr-mirror-0001", payload);
        rabbitTemplate.convertAndSend(MessagingConstants.EVENTS_EXCHANGE, type, envelope, message -> {
            message.getMessageProperties().setType(type);
            message.getMessageProperties().setMessageId(eventId.toString());
            message.getMessageProperties().setHeader(MessagingConstants.HEADER_CORRELATION_ID, "corr-mirror-0001");
            return message;
        });
    }

    @SafeVarargs
    private static Map<String, Object> created(String date, Map<String, Object>... shares) {
        return Map.of("expenseId", EXPENSE, "groupId", 7, "groupName", "Ev", "description", "Market",
                "amount", "100.00", "currency", "TRY", "category", "FOOD", "actorName", "Ad Soyad",
                "expenseDate", date, "shares", List.of(shares));
    }

    @SafeVarargs
    private static Map<String, Object> updated(long version, String date, Map<String, Object>... shares) {
        return Map.of("expenseId", EXPENSE, "version", version, "groupId", 7, "groupName", "Ev",
                "description", "Market", "expenseDate", date, "shares", List.of(shares));
    }

    private static Map<String, Object> share(long userId, String amount) {
        return Map.of("userId", userId, "amount", amount);
    }

    private int rows(String condition) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM transactions WHERE source = 'GROUP' AND " + condition,
                Integer.class);
    }

    private String amountOf(long userId) {
        List<String> amounts = jdbc.queryForList(
                "SELECT amount FROM transactions WHERE user_id = ? AND deleted_at IS NULL", String.class, userId);
        return amounts.isEmpty() ? "" : amounts.getFirst();
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("15 sn içinde beklenen duruma ulaşılmadı");
            }
            Thread.sleep(50);
        }
    }
}
