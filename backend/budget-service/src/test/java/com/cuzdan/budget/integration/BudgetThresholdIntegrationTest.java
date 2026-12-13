package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.event.BudgetThresholdExceededEvent;
import com.cuzdan.budget.service.BudgetThresholdChecker;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.RabbitEventProbe;
import com.cuzdan.common.messaging.MessagingConstants;
import java.time.Duration;
import java.util.Map;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Bütçe eşiği uçtan uca (3.6): gerçek HTTP istekleri, gerçek şema ve olayı commit SONRASI toplayan bir dinleyici
 * (RabbitMQ adaptörü IntegrationEventRelay ile aynı mekanizma). Böylece "olay yalnızca commit edilirse gider"
 * kuralı da sınanır.
 */
class BudgetThresholdIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 9001L;
    private static final String DEC = "2026-12";

    @TestConfiguration
    static class CollectorConfig {
        @Bean
        EventCollector eventCollector() {
            return new EventCollector();
        }
    }

    static class EventCollector {
        final List<BudgetThresholdExceededEvent> events = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void on(BudgetThresholdExceededEvent event) {
            events.add(event);
        }
    }

    @Autowired
    private EventCollector collector;
    @Autowired
    private BudgetThresholdChecker checker;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private RabbitAdmin rabbitAdmin;
    @Autowired
    private RabbitTemplate rabbitTemplate;

    private long groceryBudget;

    @BeforeEach
    void setUp() throws Exception {
        collector.events.clear();
        groceryBudget = createBudget("{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"1000\"}".formatted(GROCERY, DEC));
    }

    @Test
    void eklemeGuncellemeVeOdemeUyariUretir() throws Exception {
        expense("700.00", "2026-12-01");
        assertThat(collector.events).isEmpty();

        long tx = expense("100.00", "2026-12-02");                // 800 → %80
        assertThat(collector.events).singleElement().satisfies(e -> {
            assertThat(e.alertLevel()).isEqualTo(80);
            assertThat(e.budgetId()).isEqualTo(groceryBudget);
            assertThat(e.categoryName()).isEqualTo("Market");
            assertThat(e.spentAmount()).isEqualByComparingTo("800.00");
            assertThat(e.userId()).isEqualTo(USER);
        });
        assertThat(lastAlertLevel()).isEqualTo(80);

        expense("50.00", "2026-12-03");                           // 850: aynı seviye, yeni olay yok
        assertThat(collector.events).hasSize(1);

        // Güncelleme: 100 → 400 → 1150, limit aşıldı
        as(put("/api/transactions/" + tx), """
                {"type":"EXPENSE","categoryId":%d,"amount":"400.00","transactionDate":"2026-12-02"}""".formatted(GROCERY))
                .andExpect(status().isOk());
        assertThat(collector.events).hasSize(2);
        assertThat(collector.events.get(1).alertLevel()).isEqualTo(100);
        assertThat(lastAlertLevel()).isEqualTo(100);
    }

    @Test
    void uyariRabbitMqyaZarflaVeCorrelationIdIleGider() throws Exception {
        try (RabbitEventProbe probe = RabbitEventProbe.listen(rabbitAdmin, rabbitTemplate, "budget.#")) {
            as(post("/api/transactions").header("X-Correlation-Id", "corr-budget-0001"), """
                    {"type":"EXPENSE","categoryId":%d,"amount":"850.00","transactionDate":"2026-12-04"}""".formatted(GROCERY))
                    .andExpect(status().isCreated());

            RabbitEventProbe.Received received = probe.next(Duration.ofSeconds(10));
            assertThat(received).isNotNull();
            assertThat(received.envelope().eventType()).isEqualTo("budget.threshold.exceeded");
            assertThat(received.envelope().producer()).isEqualTo("budget-service");
            assertThat(received.envelope().correlationId()).isEqualTo("corr-budget-0001");
            assertThat(received.header(MessagingConstants.HEADER_CORRELATION_ID)).hasToString("corr-budget-0001");
            Map<String, Object> payload = received.envelope().payload();
            assertThat(payload).containsEntry("userId", (int) USER).containsEntry("alertLevel", 80)
                    .containsEntry("categoryName", "Market").containsEntry("period", "2026-12");
            assertThat(((Number) payload.get("spentAmount")).doubleValue()).isEqualTo(850.0);

            // Rollback: olay yayınlanmaz
            transactionTemplate.executeWithoutResult(status -> {
                jdbc.update("""
                        INSERT INTO transactions (user_id, category_id, type, amount, currency, transaction_date,
                            source, created_at, updated_at)
                        VALUES (?, ?, 'EXPENSE', 500, 'TRY', '2026-12-10', 'MANUAL', UTC_TIMESTAMP(6),
                            UTC_TIMESTAMP(6))""", USER, GROCERY);
                checker.check(USER, LocalDate.parse("2026-12-10"));
                status.setRollbackOnly();
            });
            assertThat(probe.next(Duration.ofSeconds(1))).isNull();
        }
    }

    @Test
    void silmeSeviyeyiDusururYenidenAsilincaTekrarUyarir() throws Exception {
        long big = expense("1200.00", "2026-12-05");
        assertThat(collector.events).singleElement().extracting(BudgetThresholdExceededEvent::alertLevel).isEqualTo(100);

        as(delete("/api/transactions/" + big)).andExpect(status().isNoContent());
        assertThat(lastAlertLevel()).isZero();
        assertThat(collector.events).hasSize(1);   // düşüş bildirilmez

        expense("1001.00", "2026-12-06");
        assertThat(collector.events).hasSize(2);
    }

    @Test
    void baskaAyaTasinanGiderEskiAyiDusururYeniAyiKontrolEder() throws Exception {
        createBudget("{\"categoryId\":%d,\"period\":\"2027-01\",\"limitAmount\":\"500\"}".formatted(GROCERY));
        long tx = expense("900.00", "2026-12-10");
        assertThat(lastAlertLevel()).isEqualTo(80);

        as(put("/api/transactions/" + tx), """
                {"type":"EXPENSE","categoryId":%d,"amount":"900.00","transactionDate":"2027-01-10"}""".formatted(GROCERY))
                .andExpect(status().isOk());

        assertThat(lastAlertLevel()).isZero();
        assertThat(collector.events).hasSize(2);
        assertThat(collector.events.get(1).period()).hasToString("2027-01");
        assertThat(collector.events.get(1).alertLevel()).isEqualTo(100);
    }

    @Test
    void faturaOdemesiDeEsigiKontrolEder() throws Exception {
        createBudget("{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"500\"}".formatted(BILL, DEC));
        long bill = json(as(post("/api/bills"), """
                {"name":"Elektrik","categoryId":%d,"amount":"450","dueDate":"2026-12-20"}""".formatted(BILL))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();

        as(post("/api/bills/" + bill + "/pay"), "{\"paidDate\":\"2026-12-09\"}").andExpect(status().isOk());

        assertThat(collector.events).singleElement().satisfies(e -> {
            assertThat(e.categoryName()).isEqualTo("Fatura");
            assertThat(e.percent()).isEqualByComparingTo("90.0");
        });
    }

    @Test
    void gelirVeButcesiOlmayanAyUyarmaz() throws Exception {
        as(post("/api/transactions"), """
                {"type":"INCOME","categoryId":%d,"amount":"50000","transactionDate":"2026-12-01"}""".formatted(SALARY))
                .andExpect(status().isCreated());
        expense("5000.00", "2026-11-15");

        assertThat(collector.events).isEmpty();
    }

    @Test
    void toplamButceTumKategorilerinGiderleriyleUyarir() throws Exception {
        long total = createBudget("{\"period\":\"%s\",\"limitAmount\":\"2000\"}".formatted(DEC));
        expense("900.00", "2026-12-01");                             // Market: kategori bütçesi %90 → kendi uyarısı
        as(post("/api/transactions"), """
                {"type":"EXPENSE","categoryId":%d,"amount":"700.00","transactionDate":"2026-12-02"}""".formatted(RENT))
                .andExpect(status().isCreated());                    // toplam 1600 = %80

        assertThat(collector.events).extracting(BudgetThresholdExceededEvent::budgetId,
                        BudgetThresholdExceededEvent::categoryName, BudgetThresholdExceededEvent::alertLevel)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(groceryBudget, "Market", 80),
                        org.assertj.core.groups.Tuple.tuple(total, null, 80));
        assertThat(collector.events.get(1).categoryId()).isNull();
        assertThat(collector.events.get(1).spentAmount()).isEqualByComparingTo("1600.00");
    }

    @Test
    void rollbackOlursaOlayGitmezSeviyeKaydedilmez() {
        transactionTemplate.executeWithoutResult(status -> {
            jdbc.update("""
                    INSERT INTO transactions (user_id, category_id, type, amount, currency, transaction_date, source,
                        created_at, updated_at)
                    VALUES (?, ?, 'EXPENSE', 2000, 'TRY', '2026-12-10', 'MANUAL', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                    USER, GROCERY);
            checker.check(USER, LocalDate.parse("2026-12-10"));
            status.setRollbackOnly();
        });

        assertThat(collector.events).isEmpty();
        assertThat(lastAlertLevel()).isZero();
    }

    @Test
    void ayniAndaGelenIkiGiderAyniUyariyiIkiKezUretmez() throws Exception {
        expense("700.00", "2026-12-01");
        // İkisi de tek başına %80'i geçirir; kilit olmasa ikisi de last_alert_level = 0 görüp olay yayınlayabilirdi
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> results = List.of(
                    pool.submit(() -> { start.await(); return expense("150.00", "2026-12-02"); }),
                    pool.submit(() -> { start.await(); return expense("150.00", "2026-12-03"); }));
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(collector.events).hasSize(1);
        assertThat(collector.events.getFirst().alertLevel()).isEqualTo(80);
        assertThat(lastAlertLevel()).isEqualTo(80);
    }

    // ---------- yardımcılar ----------

    private int lastAlertLevel() {
        return jdbc.queryForObject("SELECT last_alert_level FROM budgets WHERE id = ?", Integer.class, groceryBudget);
    }

    private long createBudget(String body) throws Exception {
        return json(as(post("/api/budgets"), body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private long expense(String amount, String date) throws Exception {
        return json(as(post("/api/transactions"), """
                {"type":"EXPENSE","categoryId":%d,"amount":"%s","transactionDate":"%s"}""".formatted(GROCERY, amount, date))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private ResultActions as(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(USER)));
    }

    private ResultActions as(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(USER))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
