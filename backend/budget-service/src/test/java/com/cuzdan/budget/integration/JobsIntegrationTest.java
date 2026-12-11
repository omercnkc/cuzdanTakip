package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.event.BillDueReminderEvent;
import com.cuzdan.budget.event.BillOverdueEvent;
import com.cuzdan.budget.event.BudgetThresholdExceededEvent;
import com.cuzdan.budget.event.SubscriptionChargedEvent;
import com.cuzdan.budget.event.SubscriptionReminderEvent;
import com.cuzdan.budget.job.BillOverdueJob;
import com.cuzdan.budget.job.BillReminderJob;
import com.cuzdan.budget.job.JobResult;
import com.cuzdan.budget.job.ScheduledJob;
import com.cuzdan.budget.job.SubscriptionChargeJob;
import com.cuzdan.budget.job.SubscriptionCharger;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.job.SubscriptionReminderJob;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.MutableClock;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Job'lar gerçek şema üzerinde (3.8): veri API ile "geçmiş bir günde" eklenir, saat ileri sarılır, job bean'i
 * doğrudan çağrılır (cron testlerde kapalı). Olaylar commit sonrası toplanır, yani yalnızca kalıcı işler sayılır.
 */
class JobsIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 9101L;
    private static final long SUBSCRIPTION_CATEGORY = 9L;   // V2: 'Abonelik'

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        @Bean
        Events events() {
            return new Events();
        }
    }

    static class Events {
        final List<Object> all = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void charged(SubscriptionChargedEvent event) {
            all.add(event);
        }

        @TransactionalEventListener
        void reminder(SubscriptionReminderEvent event) {
            all.add(event);
        }

        @TransactionalEventListener
        void billReminder(BillDueReminderEvent event) {
            all.add(event);
        }

        @TransactionalEventListener
        void overdue(BillOverdueEvent event) {
            all.add(event);
        }

        @TransactionalEventListener
        void threshold(BudgetThresholdExceededEvent event) {
            all.add(event);
        }

        <T> List<T> of(Class<T> type) {
            return all.stream().filter(type::isInstance).map(type::cast).toList();
        }
    }

    @Autowired
    private MutableClock clock;
    @Autowired
    private Clock injectedClock;
    @Autowired
    private Events events;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private SubscriptionChargeJob subscriptionChargeJob;
    @Autowired
    private SubscriptionCharger subscriptionCharger;
    @Autowired
    private SubscriptionRepository subscriptionRepository;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private SubscriptionReminderJob subscriptionReminderJob;
    @Autowired
    private BillReminderJob billReminderJob;
    @Autowired
    private BillOverdueJob billOverdueJob;

    @BeforeEach
    void setUp() {
        clock.setToday(day("2026-12-01"));
        events.all.clear();
        assertThat(injectedClock).isSameAs(clock);
    }

    // ---------- SubscriptionChargeJob ----------

    @Test
    void kapaliKalinanGunlerTelafiEdilirTekrarCalismaYenidenYazmaz() throws Exception {
        long netflix = subscription("Netflix", "229.99", "MONTHLY", "2026-12-05", null, 3, true);
        long gym = subscription("Spor Salonu", "150", "WEEKLY", "2026-12-03", null, 3, true);

        // Servis 3–5 Aralık kapalıydı; 6 Aralık'ta ilk çalışma ikisini de kendi tarihleriyle yazar
        clock.setToday(day("2026-12-06"));
        JobResult result = run(subscriptionChargeJob);

        assertThat(result.counts()).containsExactly(entry("subscriptions", 2), entry("charged", 2),
                entry("cancelled", 0), entry("failed", 0));
        assertThat(jdbc.queryForList("""
                SELECT source_ref_id, transaction_date, amount, source, description FROM transactions
                WHERE user_id = ? ORDER BY transaction_date""", USER))
                .extracting(row -> List.of(row.get("source_ref_id"), row.get("transaction_date").toString(),
                        row.get("amount").toString(), row.get("source"), row.get("description")))
                .containsExactly(
                        List.of(gym, "2026-12-03", "150.00", "SUBSCRIPTION", "Spor Salonu"),
                        List.of(netflix, "2026-12-05", "229.99", "SUBSCRIPTION", "Netflix"));
        assertThat(nextBillingDate(gym)).isEqualTo("2026-12-10");
        assertThat(nextBillingDate(netflix)).isEqualTo("2027-01-05");
        assertThat(events.of(SubscriptionChargedEvent.class)).extracting(SubscriptionChargedEvent::billingDate)
                .containsExactlyInAnyOrder(day("2026-12-03"), day("2026-12-05"));

        // Aynı gün tekrar (ör. elle tetikleme): ödeme günü ileri alındığı için yeni gider yok
        JobResult again = run(subscriptionChargeJob);
        assertThat(again.counts()).containsEntry("charged", 0);
        assertThat(transactionCount()).isEqualTo(2);

        // Abonelik gideri kullanıcı tarafından düzenlenemez
        as(get("/api/transactions")).andExpect(jsonPath("$.page.content[0].editable").value(false));
    }

    @Test
    void bitisTarihiGecenAbonelikSonOdemesiYazilipIptalEdilir() throws Exception {
        clock.setToday(day("2026-11-10"));
        long id = subscription("Dergi", "40", "MONTHLY", "2026-11-10", "2026-12-15", 3, true);

        clock.setToday(day("2026-12-20"));
        JobResult result = run(subscriptionChargeJob);

        assertThat(result.counts()).containsEntry("charged", 2).containsEntry("cancelled", 1);
        assertThat(jdbc.queryForList("SELECT transaction_date FROM transactions WHERE user_id = ? ORDER BY 1",
                String.class, USER)).containsExactly("2026-11-10", "2026-12-10");
        as(get("/api/subscriptions/" + id)).andExpect(jsonPath("$.status").value("CANCELLED"));

        // İptal edilen abonelik bir daha işlenmez
        clock.setToday(day("2027-01-20"));
        assertThat(run(subscriptionChargeJob).counts()).containsEntry("subscriptions", 0);
    }

    @Test
    void otomatikGiderKapaliysaGiderYokOlayVar() throws Exception {
        long id = subscription("Bulut", "99", "MONTHLY", "2026-12-01", null, 3, false);

        run(subscriptionChargeJob);

        assertThat(transactionCount()).isZero();
        assertThat(nextBillingDate(id)).isEqualTo("2027-01-01");
        assertThat(events.of(SubscriptionChargedEvent.class)).singleElement()
                .satisfies(e -> assertThat(e.expenseCreated()).isFalse());
    }

    @Test
    void durdurulanAbonelikUcretlendirilmez() throws Exception {
        long id = subscription("Netflix", "229.99", "MONTHLY", "2026-12-01", null, 3, true);
        as(patch("/api/subscriptions/" + id + "/status"), "{\"status\":\"PAUSED\"}").andExpect(status().isOk());

        assertThat(run(subscriptionChargeJob).counts()).containsEntry("subscriptions", 0);
        assertThat(transactionCount()).isZero();
    }

    @Test
    void abonelikGideriButceEsiginiKontrolEder() throws Exception {
        as(post("/api/budgets"), "{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"200\"}"
                .formatted(SUBSCRIPTION_CATEGORY)).andExpect(status().isCreated());
        subscription("Netflix", "229.99", "MONTHLY", "2026-12-01", null, 3, true);

        run(subscriptionChargeJob);

        assertThat(events.of(BudgetThresholdExceededEvent.class)).singleElement()
                .satisfies(e -> assertThat(e.alertLevel()).isEqualTo(100));
    }

    @Test
    void ikiKopyaAyniAndaCalistirirsaAbonelikBirKezUcretlendirilir() throws Exception {
        // ShedLock'un asıl amacı (3.7): iki sunucu 00:10'da aynı anda tetiklenir, aynı Redis'i paylaşır
        subscription("Netflix", "229.99", "MONTHLY", "2026-12-01", null, 3, true);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<JobResult> results;
        try {
            List<Future<JobResult>> futures = List.of(
                    pool.submit(() -> { start.await(); return subscriptionChargeJob.run(); }),
                    pool.submit(() -> { start.await(); return subscriptionChargeJob.run(); }));
            start.countDown();
            results = new ArrayList<>();
            for (Future<JobResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(results).filteredOn(Objects::nonNull).singleElement()
                .satisfies(result -> assertThat(result.counts()).containsEntry("charged", 1));
        assertThat(results).filteredOn(Objects::isNull).hasSize(1);   // diğer kopya kilidi alamadı, hiç çalışmadı
        assertThat(transactionCount()).isEqualTo(1);
        assertThat(events.of(SubscriptionChargedEvent.class)).hasSize(1);
    }

    @Test
    void jobCalisirkenKullaniciDegistirirseJobunYazdigiTamamenGeriAlinir() throws Exception {
        long id = subscription("Netflix", "229.99", "MONTHLY", "2026-12-01", null, 3, true);
        TransactionTemplate userRequest = new TransactionTemplate(transactionManager);
        userRequest.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // Job aboneliği okudu (version 0); o arada kullanıcı durdurdu (version 1); job eski kopyayla yazmaya çalışır
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            subscriptionRepository.findById(id).orElseThrow();
            userRequest.executeWithoutResult(inner -> jdbc.update(
                    "UPDATE subscriptions SET status = 'PAUSED', version = version + 1 WHERE id = ?", id));
            subscriptionCharger.charge(id, day("2026-12-01"));
        })).isInstanceOf(OptimisticLockingFailureException.class);

        // Gider de tarih ilerlemesi de geri alındı, olay gitmedi; kullanıcının değişikliği kaldı
        assertThat(transactionCount()).isZero();
        assertThat(nextBillingDate(id)).isEqualTo("2026-12-01");
        assertThat(jdbc.queryForObject("SELECT status FROM subscriptions WHERE id = ?", String.class, id))
                .isEqualTo("PAUSED");
        assertThat(events.all).isEmpty();
    }

    // ---------- SubscriptionReminderJob ----------

    @Test
    void abonelikHatirlatmasiTamGunundeGider() throws Exception {
        long spotify = subscription("Spotify", "59.99", "MONTHLY", "2026-12-04", null, 3, true);   // 3 gün kala: bugün
        long yearly = subscription("Alan adı", "300", "YEARLY", "2026-12-06", null, 5, true);      // 5 gün kala: bugün
        subscription("Gün sayısı tutmuyor", "10", "MONTHLY", "2026-12-04", null, 2, true);
        subscription("Hatırlatma yok", "10", "MONTHLY", "2026-12-04", null, 0, true);
        subscription("Bitecek", "10", "MONTHLY", "2026-11-04", "2026-12-03", 3, true);   // ödeme 4 Ara, bitiş 3 Ara
        long paused = subscription("Durdurulmuş", "10", "MONTHLY", "2026-12-04", null, 3, true);
        as(patch("/api/subscriptions/" + paused + "/status"), "{\"status\":\"PAUSED\"}").andExpect(status().isOk());

        JobResult result = run(subscriptionReminderJob);

        assertThat(result.counts()).containsEntry("reminded", 2);
        assertThat(events.of(SubscriptionReminderEvent.class))
                .extracting(SubscriptionReminderEvent::subscriptionId, SubscriptionReminderEvent::daysLeft)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(spotify, 3),
                        org.assertj.core.groups.Tuple.tuple(yearly, 5));
    }

    // ---------- BillOverdueJob ----------

    @Test
    void sonGunuGecenFaturaBirKezGecikmisOlur() throws Exception {
        long late = bill("Elektrik", "845.50", "2026-12-05");
        long dueToday = bill("Su", "120", "2026-12-06");
        long paid = bill("Doğalgaz", "600", "2026-12-03");
        as(post("/api/bills/" + paid + "/pay"), "{\"paidDate\":\"2026-12-01\"}").andExpect(status().isOk());

        clock.setToday(day("2026-12-06"));
        assertThat(run(billOverdueJob).counts()).containsExactly(entry("overdue", 1), entry("failed", 0));

        assertThat(billStatus(late)).isEqualTo("OVERDUE");
        assertThat(billStatus(dueToday)).isEqualTo("PENDING");   // son gün bugün: henüz gecikmedi
        assertThat(billStatus(paid)).isEqualTo("PAID");
        assertThat(events.of(BillOverdueEvent.class)).singleElement()
                .satisfies(e -> assertThat(e.billId()).isEqualTo(late));

        assertThat(run(billOverdueJob).counts()).containsEntry("overdue", 0);   // olay tekrar gitmez
        assertThat(events.of(BillOverdueEvent.class)).hasSize(1);
    }

    // ---------- BillReminderJob ----------

    @Test
    void faturaHatirlatmasi3GunKalaVeSonGun() throws Exception {
        long today = bill("Su", "120", "2026-12-01");
        long inThreeDays = bill("Elektrik", "845.50", "2026-12-04");
        bill("Yarın", "10", "2026-12-02");
        long paid = bill("Ödenmiş", "10", "2026-12-04");
        as(post("/api/bills/" + paid + "/pay"), "{\"paidDate\":\"2026-12-01\"}").andExpect(status().isOk());

        assertThat(run(billReminderJob).counts()).containsEntry("reminded", 2);
        assertThat(events.of(BillDueReminderEvent.class))
                .extracting(BillDueReminderEvent::billId, BillDueReminderEvent::daysLeft)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(today, 0),
                        org.assertj.core.groups.Tuple.tuple(inThreeDays, 3));
    }

    @Test
    void elleTetiklemeUcuDevDisindaYok() throws Exception {
        mvc.perform(post("/internal/jobs/billOverdueJob/run").header("X-Internal-Api-Key", "test-internal-key"))
                .andExpect(status().isNotFound());
    }

    // ---------- yardımcılar ----------

    /** Job'u çalıştırır ve kilidini siler: aynı testte ikinci çalışma lockAtLeastFor'a takılmasın. */
    private JobResult run(ScheduledJob job) {
        JobResult result = job.run();
        assertThat(result).as("kilit alınamadı").isNotNull();
        redisTemplate.delete("job-lock:budget:" + job.name());
        return result;
    }

    private long subscription(String name, String amount, String cycle, String start, String end, int reminder,
                              boolean autoCreate) throws Exception {
        String body = """
                {"name":"%s","categoryId":%d,"amount":"%s","billingCycle":"%s","startDate":"%s",%s
                 "reminderDaysBefore":%d,"autoCreateExpense":%b}""".formatted(name, SUBSCRIPTION_CATEGORY, amount,
                cycle, start, end == null ? "" : "\"endDate\":\"" + end + "\",", reminder, autoCreate);
        return json(as(post("/api/subscriptions"), body).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private long bill(String name, String amount, String dueDate) throws Exception {
        return json(as(post("/api/bills"), """
                {"name":"%s","categoryId":%d,"amount":"%s","dueDate":"%s"}""".formatted(name, BILL, amount, dueDate))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String nextBillingDate(long id) {
        return jdbc.queryForObject("SELECT next_billing_date FROM subscriptions WHERE id = ?", String.class, id);
    }

    private String billStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM bills WHERE id = ?", String.class, id);
    }

    private int transactionCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM transactions WHERE user_id = ?", Integer.class, USER);
    }

    private static LocalDate day(String value) {
        return LocalDate.parse(value);
    }

    private ResultActions as(MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(USER)));
    }

    private ResultActions as(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(USER))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
