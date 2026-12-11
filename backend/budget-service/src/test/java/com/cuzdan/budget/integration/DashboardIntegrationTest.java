package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.MutableClock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/** Dashboard özeti gerçek şema ve gerçek kayıtlarla (4.2). Bugün 11 Aralık 2026; "yaklaşan" 18 Aralık'a kadar. */
class DashboardIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 9301L;
    private static final long OTHER = 9302L;
    private static final long SUBSCRIPTION_CATEGORY = 9L;   // V2: 'Abonelik'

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

    @BeforeEach
    void today() {
        clock.setToday(LocalDate.parse("2026-12-11"));
    }

    @Test
    void ozetSecilenAyinToplamlariVeBugunGoreYaklasanlar() throws Exception {
        // Aralık: maaş 30.000; Market 300; Kira 5000; ödenen Su faturası 100 (bugün gider olur) → gider 5400
        transaction(USER, "INCOME", SALARY, "30000.00", "2026-12-01");
        transaction(USER, "EXPENSE", GROCERY, "300.00", "2026-12-01");
        transaction(USER, "EXPENSE", RENT, "5000.00", "2026-12-05");
        transaction(USER, "EXPENSE", BILL, "200.00", "2026-11-30");
        long deleted = transaction(USER, "EXPENSE", GROCERY, "999.00", "2026-12-03");
        as(USER, delete("/api/transactions/" + deleted)).andExpect(status().isNoContent());
        transaction(OTHER, "EXPENSE", GROCERY, "777.00", "2026-12-02");

        budget("{\"period\":\"2026-12\",\"limitAmount\":\"10000\"}");
        budget("{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"500\"}".formatted(GROCERY));

        subscription("Netflix", "2026-12-14");                 // 3 gün sonra: yaklaşan
        subscription("Spotify", "2026-12-25");                 // pencere dışı
        long paused = subscription("Dergi", "2026-12-13");     // durdurulmuş: gösterilmez
        as(USER, patch("/api/subscriptions/" + paused + "/status"), "{\"status\":\"PAUSED\"}").andExpect(status().isOk());

        bill("Doğalgaz", "2026-12-01");                         // gecikmiş: gösterilir
        bill("İnternet", "2026-12-18");                         // tam 7 gün sonra: gösterilir
        bill("Telefon", "2026-12-19");                          // pencere dışı
        long water = bill("Su", "2026-12-12");                  // ödendi: gösterilmez
        as(USER, post("/api/bills/" + water + "/pay"), "{\"paidAmount\":\"100\"}").andExpect(status().isOk());

        JsonNode summary = summary("");
        assertThat(summary.get("period").asString()).isEqualTo("2026-12");
        assertThat(summary.get("totalIncome").asDouble()).isEqualTo(30000.00);
        assertThat(summary.get("totalExpense").asDouble()).isEqualTo(5400.00);
        assertThat(summary.get("net").asDouble()).isEqualTo(24600.00);
        assertThat(summary.get("budgetUsagePercent").asDouble()).isEqualTo(54.0);
        assertThat(names(summary.get("budgets"), "category")).containsExactly(null, "Market");
        assertThat(summary.at("/budgets/1/level").asString()).isEqualTo("NORMAL");

        assertThat(names(summary.get("upcomingSubscriptions"), null)).containsExactly("Netflix");
        assertThat(names(summary.get("upcomingBills"), null)).containsExactly("Doğalgaz", "İnternet");
        assertThat(summary.at("/upcomingBills/0/status").asString()).isEqualTo("OVERDUE");

        // Son 5: en yeni tarih önce, aynı gün son eklenen önce; silinen ve başkasınınki yok
        List<Double> amounts = new ArrayList<>();
        summary.get("recentTransactions").forEach(t -> amounts.add(t.get("amount").asDouble()));
        assertThat(amounts).containsExactly(100.0, 5000.0, 300.0, 30000.0, 200.0);

        // Geçmiş ay: toplamlar o aya göre, yaklaşanlar yine bugüne göre
        JsonNode november = summary("?period=2026-11");
        assertThat(november.get("totalIncome").asDouble()).isZero();
        assertThat(november.get("totalExpense").asDouble()).isEqualTo(200.00);
        assertThat(november.get("net").asDouble()).isEqualTo(-200.00);
        assertThat(november.get("budgetUsagePercent").isNull()).isTrue();
        assertThat(november.get("budgets")).isEmpty();
        assertThat(november.get("upcomingBills")).hasSize(2);
    }

    @Test
    void ilkKullanimdaHerSeyBos() throws Exception {
        JsonNode summary = summary("");
        assertThat(summary.get("totalIncome").asDouble()).isZero();
        assertThat(summary.get("net").asDouble()).isZero();
        assertThat(summary.get("budgetUsagePercent").isNull()).isTrue();
        assertThat(summary.get("budgets")).isEmpty();
        assertThat(summary.get("upcomingSubscriptions")).isEmpty();
        assertThat(summary.get("upcomingBills")).isEmpty();
        assertThat(summary.get("recentTransactions")).isEmpty();
        // Tel üzerinde iki ondalık
        assertThat(as(USER, get("/api/dashboard/summary")).andReturn().getResponse().getContentAsString())
                .contains("\"totalIncome\":0.00", "\"net\":0.00");
    }

    @Test
    void yalnizcaKategoriButcesiVarsaKullanimYuzdesiNull() throws Exception {
        budget("{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"500\"}".formatted(GROCERY));
        transaction(USER, "EXPENSE", GROCERY, "450.00", "2026-12-02");

        JsonNode summary = summary("");
        assertThat(summary.get("budgetUsagePercent").isNull()).isTrue();
        assertThat(summary.at("/budgets/0/percent").asDouble()).isEqualTo(90.0);
        assertThat(summary.at("/budgets/0/level").asString()).isEqualTo("WARNING");
    }

    @Test
    void gecersizAyVeOturumsuzIstek() throws Exception {
        as(USER, get("/api/dashboard/summary?period=2026-13")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/dashboard/summary")).andExpect(status().isUnauthorized());
    }

    // ---------- yardımcılar ----------

    private JsonNode summary(String query) throws Exception {
        return json(as(USER, get("/api/dashboard/summary" + query)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    /** Liste öğelerinin adları; nested verilirse öğe.nested.name (null nested → null). */
    private static List<String> names(JsonNode array, String nested) {
        List<String> names = new ArrayList<>();
        array.forEach(item -> {
            JsonNode owner = nested == null ? item : item.get(nested);
            names.add(owner == null || owner.isNull() ? null : owner.get("name").asString());
        });
        return names;
    }

    private long transaction(long userId, String type, long categoryId, String amount, String date) throws Exception {
        return id(as(userId, post("/api/transactions"), """
                {"type":"%s","categoryId":%d,"amount":"%s","transactionDate":"%s"}"""
                .formatted(type, categoryId, amount, date)));
    }

    private void budget(String body) throws Exception {
        as(USER, post("/api/budgets"), body).andExpect(status().isCreated());
    }

    private long subscription(String name, String startDate) throws Exception {
        return id(as(USER, post("/api/subscriptions"), """
                {"name":"%s","categoryId":%d,"amount":"99.90","billingCycle":"MONTHLY","startDate":"%s"}"""
                .formatted(name, SUBSCRIPTION_CATEGORY, startDate)));
    }

    private long bill(String name, String dueDate) throws Exception {
        return id(as(USER, post("/api/bills"), """
                {"name":"%s","categoryId":%d,"amount":"150.00","dueDate":"%s"}""".formatted(name, BILL, dueDate)));
    }

    private long id(ResultActions created) throws Exception {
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
