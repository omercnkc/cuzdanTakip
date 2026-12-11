package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.job.BillOverdueJob;
import com.cuzdan.budget.job.SubscriptionCharger;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.MutableClock;
import java.time.LocalDate;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Dashboard ve rapor önbelleği gerçek Redis ve MySQL ile (4.3): sonuç önbellekten gelir; kullanıcının verisini
 * değiştiren her yazma o kullanıcının anahtarlarını commit sonrası siler, başkasınınkine dokunmaz.
 * Önbellekten okunduğunu kanıtlamak için DB, servis atlanarak (JDBC) değiştirilir: yanıt değişmiyorsa önbellektir.
 */
class ReportCacheIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 9401L;
    private static final long OTHER = 9402L;
    private static final long SUBSCRIPTION_CATEGORY = 9L;   // V2: 'Abonelik'
    private static final String TODAY = "2026-12-11";

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private MutableClock clock;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private SubscriptionCharger charger;
    @Autowired
    private BillOverdueJob billOverdueJob;

    @BeforeEach
    void today() {
        clock.setToday(LocalDate.parse(TODAY));
    }

    @Test
    void anahtarBicimiVeSonucOnbellektenGelir() throws Exception {
        long id = transaction(USER, GROCERY, "100.00");
        assertThat(totalExpense()).isEqualTo("100.00");
        report("/api/reports/monthly-trend?months=3");
        report("/api/reports/category-distribution");

        assertThat(keys(USER)).containsExactly(
                "budget:dashboard:%d:summary:-:%s".formatted(USER, TODAY),
                "budget:report:%d:categoryDistribution:-:-:-:%s".formatted(USER, TODAY),
                "budget:report:%d:monthlyTrend:3:%s".formatted(USER, TODAY));

        // Servisi atlayarak DB'yi değiştir: önbellek silinmediği için eski değer döner
        jdbc.update("UPDATE transactions SET amount = 999 WHERE id = ?", id);
        assertThat(totalExpense()).isEqualTo("100.00");

        // Gün değişince anahtar da değişir: yeni gün güncel veriyi görür
        clock.setToday(LocalDate.parse("2026-12-12"));
        assertThat(totalExpense()).isEqualTo("999.00");
    }

    @Test
    void islemEkleninceYalnizcaOKullanicininAnahtarlariSilinir() throws Exception {
        transaction(USER, GROCERY, "100.00");
        warm(USER);
        warm(OTHER);

        transaction(USER, GROCERY, "50.00");

        assertThat(keys(USER)).isEmpty();
        assertThat(keys(OTHER)).hasSize(2);
        assertThat(totalExpense()).isEqualTo("150.00");
    }

    @Test
    void herYazmaIslemiOnbellegiSiler() throws Exception {
        long tx = transaction(USER, GROCERY, "100.00");
        assertEvicts(put("/api/transactions/" + tx), """
                {"type":"EXPENSE","categoryId":%d,"amount":"120.00","transactionDate":"%s"}""".formatted(GROCERY, TODAY));

        long budget = idOf(warmThen(post("/api/budgets"), "{\"period\":\"2026-12\",\"limitAmount\":\"1000\"}"));
        assertEvicts(put("/api/budgets/" + budget), "{\"limitAmount\":\"2000\"}");
        assertEvicts(post("/api/budgets/copy?from=2026-12&to=2027-01"), null);
        assertEvicts(delete("/api/budgets/" + budget), null);

        long sub = idOf(warmThen(post("/api/subscriptions"), """
                {"name":"Netflix","categoryId":%d,"amount":"229.99","billingCycle":"MONTHLY","startDate":"2026-12-14"}"""
                .formatted(SUBSCRIPTION_CATEGORY)));
        assertEvicts(patch("/api/subscriptions/" + sub + "/status"), "{\"status\":\"PAUSED\"}");
        assertEvicts(delete("/api/subscriptions/" + sub), null);

        long bill = idOf(warmThen(post("/api/bills"), """
                {"name":"Elektrik","categoryId":%d,"amount":"300.00","dueDate":"2026-12-15"}""".formatted(BILL)));
        assertEvicts(post("/api/bills/" + bill + "/pay"), "{}");
        assertEvicts(delete("/api/bills/" + bill), null);

        // Yeni kategori hiçbir grafiği değiştirmez (henüz kaydı yok): bilerek silinmez. Ad/renk değişikliği siler.
        long category = idOf(as(USER, post("/api/categories"),
                "{\"name\":\"Kitap\",\"type\":\"EXPENSE\",\"icon\":\"bi-book\",\"color\":\"#123456\"}"));
        assertEvicts(put("/api/categories/" + category),
                "{\"name\":\"Kitaplar\",\"icon\":\"bi-book\",\"color\":\"#654321\"}");

        assertEvicts(delete("/api/transactions/" + tx), null);
    }

    @Test
    void basarisizYazmaOnbellegiSilmez() throws Exception {
        as(USER, post("/api/budgets"), "{\"period\":\"2026-12\",\"limitAmount\":\"1000\"}").andExpect(status().isCreated());
        warm(USER);

        // Aynı ay ikinci toplam bütçe: 409, transaction geri alınır, veri değişmedi
        as(USER, post("/api/budgets"), "{\"period\":\"2026-12\",\"limitAmount\":\"5\"}").andExpect(status().isConflict());

        assertThat(keys(USER)).hasSize(2);
    }

    @Test
    void sistemKategorisiDegisinceHerkesinOnbellegiSilinir() throws Exception {
        warm(USER);
        warm(OTHER);

        mvc.perform(put("/api/admin/categories/" + GROCERY).header("Authorization", bearer(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Market & Gıda\",\"icon\":\"bi-cart\",\"color\":\"#f97316\"}"))
                .andExpect(status().isOk());

        assertThat(keys(USER)).isEmpty();
        assertThat(keys(OTHER)).isEmpty();
    }

    @Test
    void abonelikJobuGiderYazincaOnbellegiSiler() throws Exception {
        long sub = idOf(as(USER, post("/api/subscriptions"), """
                {"name":"Netflix","categoryId":%d,"amount":"229.99","billingCycle":"MONTHLY","startDate":"2026-12-14"}"""
                .formatted(SUBSCRIPTION_CATEGORY)));
        clock.setToday(LocalDate.parse("2026-12-14"));
        assertThat(totalExpense()).isEqualTo("0.00");

        charger.charge(sub, LocalDate.parse("2026-12-14"));

        assertThat(keys(USER)).isEmpty();
        assertThat(totalExpense()).isEqualTo("229.99");
    }

    @Test
    void gecikmisFaturaJobuOnbellegiSiler() throws Exception {
        as(USER, post("/api/bills"), """
                {"name":"Elektrik","categoryId":%d,"amount":"300.00","dueDate":"2026-12-12"}""".formatted(BILL))
                .andExpect(status().isCreated());
        clock.setToday(LocalDate.parse("2026-12-13"));
        warm(USER);

        billOverdueJob.run();

        assertThat(keys(USER)).isEmpty();
        String body = as(USER, get("/api/dashboard/summary")).andReturn().getResponse().getContentAsString();
        assertThat(json(body).at("/upcomingBills/0/status").asString()).isEqualTo("OVERDUE");
    }

    // ---------- yardımcılar ----------

    /** Önbelleği doldur, yazmayı yap, bu kullanıcının anahtarları gitmiş olmalı. */
    private void assertEvicts(MockHttpServletRequestBuilder request, String body) throws Exception {
        warm(USER);
        assertThat(keys(USER)).isNotEmpty();
        ResultActions result = body == null ? as(USER, request) : as(USER, request, body);
        int status = result.andReturn().getResponse().getStatus();
        assertThat(status).as(request.toString()).isBetween(200, 299);
        assertThat(keys(USER)).as("yazmadan sonra kalan anahtarlar").isEmpty();
    }

    private ResultActions warmThen(MockHttpServletRequestBuilder request, String body) throws Exception {
        warm(USER);
        ResultActions result = as(USER, request, body).andExpect(status().isCreated());
        assertThat(keys(USER)).isEmpty();
        return result;
    }

    private void warm(long userId) throws Exception {
        as(userId, get("/api/dashboard/summary")).andExpect(status().isOk());
        as(userId, get("/api/reports/category-distribution")).andExpect(status().isOk());
    }

    private Set<String> keys(long userId) {
        Set<String> keys = new TreeSet<>(redis.keys("budget:dashboard:" + userId + ":*"));
        keys.addAll(redis.keys("budget:report:" + userId + ":*"));
        return keys;
    }

    private String totalExpense() throws Exception {
        String body = as(USER, get("/api/dashboard/summary")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json(body).get("totalExpense").asDecimal().setScale(2).toPlainString();
    }

    private void report(String url) throws Exception {
        as(USER, get(url)).andExpect(status().isOk());
    }

    private long transaction(long userId, long categoryId, String amount) throws Exception {
        return idOf(as(userId, post("/api/transactions"), """
                {"type":"EXPENSE","categoryId":%d,"amount":"%s","transactionDate":"%s"}"""
                .formatted(categoryId, amount, TODAY)));
    }

    private long idOf(ResultActions created) throws Exception {
        return json(created.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .get("id").asLong();
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
