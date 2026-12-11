package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.event.MonthlySummaryReadyEvent;
import com.cuzdan.budget.event.MonthlySummaryReadyEvent.BudgetSummary;
import com.cuzdan.budget.event.MonthlySummaryReadyEvent.TopCategory;
import com.cuzdan.budget.job.JobResult;
import com.cuzdan.budget.job.MonthlySummaryJob;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.MutableClock;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * MonthlySummaryJob gerçek şemayla (4.4): 1 Ocak 2027'de Aralık özeti. Toplamlar elle hesaplanan değerlerle
 * karşılaştırılır; olaylar commit sonrası toplanır (dinleyicinin gerçekten aldığı).
 */
class MonthlySummaryIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_A = 9501L;   // gelir, gider, 3 bütçe
    private static final long USER_B = 9502L;   // yalnızca gelir
    private static final long USER_C = 9503L;   // yalnızca bütçe, hiç işlem yok
    private static final long USER_D = 9504L;   // yalnızca Kasım'da işlem: Aralık özeti yok
    private static final YearMonth DECEMBER = YearMonth.of(2026, 12);

    @TestConfiguration
    static class Config {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        @Bean
        Summaries summaries() {
            return new Summaries();
        }
    }

    static class Summaries {
        final List<MonthlySummaryReadyEvent> all = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void on(MonthlySummaryReadyEvent event) {
            all.add(event);
        }
    }

    @Autowired
    private MutableClock clock;
    @Autowired
    private Summaries summaries;
    @Autowired
    private MonthlySummaryJob job;

    @BeforeEach
    void setUp() {
        summaries.all.clear();
        clock.setToday(LocalDate.parse("2027-01-01"));
    }

    @Test
    void gecenAyinOzetiHerAktifKullaniciIcinBirKez() throws Exception {
        // A — Aralık: maaş 30.000; Kira 5000, Market 300 + 150,50 → gider 5450,50 (silinen 999 ve Ocak'taki 70 sayılmaz)
        transaction(USER_A, "INCOME", SALARY, "30000.00", "2026-12-01");
        transaction(USER_A, "EXPENSE", RENT, "5000.00", "2026-12-05");
        transaction(USER_A, "EXPENSE", GROCERY, "300.00", "2026-12-01");
        transaction(USER_A, "EXPENSE", GROCERY, "150.50", "2026-12-31");
        long deleted = transaction(USER_A, "EXPENSE", GROCERY, "999.00", "2026-12-10");
        as(USER_A, delete("/api/transactions/" + deleted)).andExpect(status().isNoContent());
        transaction(USER_A, "EXPENSE", GROCERY, "70.00", "2027-01-01");
        budget(USER_A, "{\"period\":\"2026-12\",\"limitAmount\":\"5000\"}");                            // aşıldı
        budget(USER_A, "{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"400\"}".formatted(GROCERY)); // aşıldı
        budget(USER_A, "{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"6000\"}".formatted(RENT));

        transaction(USER_B, "INCOME", SALARY, "1000.00", "2026-12-15");
        budget(USER_C, "{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"500\"}".formatted(GROCERY));
        transaction(USER_D, "EXPENSE", GROCERY, "80.00", "2026-11-30");

        JobResult result = job.run();

        assertThat(result.counts()).containsEntry("users", 3);
        assertThat(summaries.all).extracting(MonthlySummaryReadyEvent::userId).containsExactly(USER_A, USER_B, USER_C);

        MonthlySummaryReadyEvent a = summaries.all.get(0);
        assertThat(a.period()).isEqualTo(DECEMBER);
        assertThat(a.totalIncome()).isEqualByComparingTo("30000.00");
        assertThat(a.totalExpense()).isEqualByComparingTo("5450.50");
        assertThat(a.net()).isEqualByComparingTo("24549.50");
        assertThat(a.transactionCount()).isEqualTo(4);
        // 5000 / 5450,50 = %91,73 → 91,7
        assertThat(a.topCategory()).isEqualTo(new TopCategory(RENT, "Kira", new BigDecimal("5000.00"), new BigDecimal("91.7")));
        // Toplam 5450,50 / 5000 = %109,01 → 109,0; aşılan: toplam ve Market (450,50 > 400)
        assertThat(a.budgets()).isEqualTo(new BudgetSummary(3, 2, new BigDecimal("109.0")));

        MonthlySummaryReadyEvent b = summaries.all.get(1);
        assertThat(b.totalIncome()).isEqualByComparingTo("1000.00");
        assertThat(b.totalExpense()).isEqualByComparingTo("0");
        assertThat(b.net()).isEqualByComparingTo("1000.00");
        assertThat(b.topCategory()).isNull();
        assertThat(b.budgets()).isNull();

        MonthlySummaryReadyEvent c = summaries.all.get(2);
        assertThat(c.transactionCount()).isZero();
        assertThat(c.totalExpense()).isEqualByComparingTo("0");
        assertThat(c.budgets()).isEqualTo(new BudgetSummary(1, 0, null));
    }

    @Test
    void kimseninKaydiYoksaOlayYok() {
        JobResult result = job.run();

        assertThat(result.counts()).containsEntry("users", 0);
        assertThat(summaries.all).isEmpty();
    }

    @Test
    void ayBasindaYalnizcaBirOncekiAyOzetlenir() throws Exception {
        clock.setToday(LocalDate.parse("2027-03-01"));
        transaction(USER_A, "EXPENSE", GROCERY, "10.00", "2027-02-28");
        transaction(USER_A, "EXPENSE", GROCERY, "20.00", "2027-03-01");

        job.run();

        assertThat(summaries.all).singleElement().satisfies(event -> {
            assertThat(event.period()).isEqualTo(YearMonth.of(2027, 2));
            assertThat(event.totalExpense()).isEqualByComparingTo("10.00");
        });
    }

    // ---------- yardımcılar ----------

    private long transaction(long userId, String type, long categoryId, String amount, String date) throws Exception {
        return json(as(userId, post("/api/transactions"), """
                {"type":"%s","categoryId":%d,"amount":"%s","transactionDate":"%s"}"""
                .formatted(type, categoryId, amount, date))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private void budget(long userId, String body) throws Exception {
        as(userId, post("/api/budgets"), body).andExpect(status().isCreated());
    }

    private ResultActions as(long userId, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request)
            throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId)));
    }

    private ResultActions as(long userId, org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                             String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
