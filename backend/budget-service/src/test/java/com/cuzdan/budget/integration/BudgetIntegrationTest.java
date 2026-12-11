package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Bütçe uç noktaları gerçek şema (uk_budgets_user_category_period dahil) ve gerçek işlem kayıtlarıyla (3.5). */
class BudgetIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_A = 8001L;
    private static final long USER_B = 8002L;
    private static final String DEC = "2026-12";

    @Test
    void olusturListeleGuncelleSil() throws Exception {
        long total = create(USER_A, "{\"period\":\"%s\",\"limitAmount\":\"5000\"}".formatted(DEC));
        long grocery = create(USER_A, "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"1500.5\",\"alertThreshold\":75}"
                .formatted(GROCERY, DEC));

        as(USER_A, get("/api/budgets").param("period", DEC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(total))
                .andExpect(jsonPath("$[0].category").isEmpty())
                .andExpect(jsonPath("$[0].period").value(DEC))
                .andExpect(jsonPath("$[0].alertThreshold").value(80))
                .andExpect(jsonPath("$[1].category.name").value("Market"))
                .andExpect(jsonPath("$[1].limitAmount").value(1500.50))
                .andExpect(jsonPath("$[1].alertThreshold").value(75));

        jdbc.update("UPDATE budgets SET last_alert_level = 80 WHERE id = ?", grocery);
        as(USER_A, put("/api/budgets/" + grocery), "{\"limitAmount\":\"2000\",\"alertThreshold\":90}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limitAmount").value(2000.00))
                .andExpect(jsonPath("$.alertThreshold").value(90));
        assertThat(jdbc.queryForObject("SELECT last_alert_level FROM budgets WHERE id = ?", Integer.class, grocery))
                .isZero();

        as(USER_A, delete("/api/budgets/" + grocery)).andExpect(status().isNoContent());
        as(USER_A, get("/api/budgets").param("period", DEC)).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void ayniAyaIkinciButceEklenemez() throws Exception {
        create(USER_A, "{\"period\":\"%s\",\"limitAmount\":\"5000\"}".formatted(DEC));
        create(USER_A, "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"1500\"}".formatted(GROCERY, DEC));

        as(USER_A, post("/api/budgets"), "{\"period\":\"%s\",\"limitAmount\":\"1\"}".formatted(DEC))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BUDGET_ALREADY_EXISTS"))
                .andExpect(jsonPath("$.message").value("Toplam bütçe için bu ayda zaten bir bütçe var"));
        as(USER_A, post("/api/budgets"), "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"1\"}".formatted(GROCERY, DEC))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Market için bu ayda zaten bir bütçe var"));

        // Başka ay ve başka kullanıcı serbest
        create(USER_A, "{\"period\":\"2027-01\",\"limitAmount\":\"5000\"}");
        create(USER_B, "{\"period\":\"%s\",\"limitAmount\":\"5000\"}".formatted(DEC));
    }

    @Test
    void durumGercekGiderlerdenHesaplanir() throws Exception {
        create(USER_A, "{\"period\":\"%s\",\"limitAmount\":\"1000\"}".formatted(DEC));
        create(USER_A, "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"500\"}".formatted(GROCERY, DEC));
        create(USER_A, "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"100\"}".formatted(RENT, DEC));

        expense(USER_A, GROCERY, "300.00", "2026-12-01");
        expense(USER_A, GROCERY, "150.50", "2026-12-31");
        long deleted = expense(USER_A, GROCERY, "999.00", "2026-12-15");
        as(USER_A, delete("/api/transactions/" + deleted)).andExpect(status().isNoContent());
        expense(USER_A, RENT, "120.00", "2026-12-05");
        expense(USER_A, BILL, "79.50", "2026-12-10");          // bütçesi yok ama toplama girer
        expense(USER_A, GROCERY, "1000.00", "2026-11-30");     // başka ay
        expense(USER_A, GROCERY, "1000.00", "2027-01-01");     // başka ay
        expense(USER_B, GROCERY, "1000.00", "2026-12-10");     // başka kullanıcı
        as(USER_A, post("/api/transactions"), """
                {"type":"INCOME","categoryId":%d,"amount":"30000","transactionDate":"2026-12-01"}""".formatted(SALARY))
                .andExpect(status().isCreated());

        // Toplam: 300 + 150,50 + 120 + 79,50 = 650 → %65; Market 450,50/500 → %90,1 (eşik 80); Kira 120/100 → aşım
        as(USER_A, get("/api/budgets/status").param("period", DEC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].category").isEmpty())
                .andExpect(jsonPath("$[0].spent").value(650.00))
                .andExpect(jsonPath("$[0].remaining").value(350.00))
                .andExpect(jsonPath("$[0].percent").value(65.0))
                .andExpect(jsonPath("$[0].level").value("NORMAL"))
                .andExpect(jsonPath("$[1].category.name").value("Kira"))
                .andExpect(jsonPath("$[1].spent").value(120.00))
                .andExpect(jsonPath("$[1].remaining").value(-20.00))
                .andExpect(jsonPath("$[1].percent").value(120.0))
                .andExpect(jsonPath("$[1].level").value("EXCEEDED"))
                .andExpect(jsonPath("$[2].category.name").value("Market"))
                .andExpect(jsonPath("$[2].spent").value(450.50))
                .andExpect(jsonPath("$[2].percent").value(90.1))
                .andExpect(jsonPath("$[2].level").value("WARNING"));
    }

    @Test
    void gecenAyiKopyala() throws Exception {
        create(USER_A, "{\"period\":\"2026-11\",\"limitAmount\":\"5000\"}");
        create(USER_A, "{\"categoryId\":%d,\"period\":\"2026-11\",\"limitAmount\":\"1500\",\"alertThreshold\":70}"
                .formatted(GROCERY));
        create(USER_A, "{\"categoryId\":%d,\"period\":\"2026-11\",\"limitAmount\":\"3000\"}".formatted(RENT));
        // Aralık'ta kira bütçesi zaten ayarlanmış: üzerine yazılmamalı
        create(USER_A, "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"3500\"}".formatted(RENT, DEC));

        as(USER_A, post("/api/budgets/copy").param("from", "2026-11").param("to", DEC))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.copied").value(2))
                .andExpect(jsonPath("$.skipped").value(1))
                .andExpect(jsonPath("$.budgets.length()").value(3))
                .andExpect(jsonPath("$.budgets[1].category.name").value("Kira"))
                .andExpect(jsonPath("$.budgets[1].limitAmount").value(3500.00))
                .andExpect(jsonPath("$.budgets[2].category.name").value("Market"))
                .andExpect(jsonPath("$.budgets[2].alertThreshold").value(70));

        // Tekrar çalıştırmak güvenli
        as(USER_A, post("/api/budgets/copy").param("from", "2026-11").param("to", DEC))
                .andExpect(jsonPath("$.copied").value(0))
                .andExpect(jsonPath("$.skipped").value(3));

        as(USER_A, post("/api/budgets/copy").param("from", DEC).param("to", DEC))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BUDGET_COPY_SAME_PERIOD"));
    }

    @Test
    void varsayilanAyIcindeBulunulanAy() throws Exception {
        String current = YearMonth.from(TimeConfig.today(Clock.systemUTC())).toString();
        create(USER_A, "{\"period\":\"%s\",\"limitAmount\":\"5000\"}".formatted(current));

        as(USER_A, get("/api/budgets")).andExpect(jsonPath("$[0].period").value(current));
        as(USER_A, get("/api/budgets/status")).andExpect(jsonPath("$[0].period").value(current));
    }

    @Test
    void dogrulamaHatalari() throws Exception {
        as(USER_A, post("/api/budgets"), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.length()").value(2));
        as(USER_A, post("/api/budgets"), "{\"period\":\"2026-13\",\"limitAmount\":\"10\"}")
                .andExpect(status().isBadRequest());
        as(USER_A, post("/api/budgets"), "{\"period\":\"%s\",\"limitAmount\":\"10\",\"alertThreshold\":0}".formatted(DEC))
                .andExpect(status().isBadRequest());
        as(USER_A, post("/api/budgets"), "{\"categoryId\":%d,\"period\":\"%s\",\"limitAmount\":\"10\"}".formatted(SALARY, DEC))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BUDGET_CATEGORY_NOT_EXPENSE"));
        as(USER_A, get("/api/budgets").param("period", "2026-13")).andExpect(status().isBadRequest());
        as(USER_A, get("/api/budgets").param("period", "2026-12-01")).andExpect(status().isBadRequest());
    }

    @Test
    void baskasininButcesineErisilemez() throws Exception {
        long id = create(USER_A, "{\"period\":\"%s\",\"limitAmount\":\"5000\"}".formatted(DEC));

        as(USER_B, put("/api/budgets/" + id), "{\"limitAmount\":\"1\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BUDGET_NOT_FOUND"));
        as(USER_B, delete("/api/budgets/" + id)).andExpect(status().isNotFound());
        as(USER_B, get("/api/budgets").param("period", DEC)).andExpect(jsonPath("$.length()").value(0));
        as(USER_B, post("/api/budgets/copy").param("from", DEC).param("to", "2027-01"))
                .andExpect(jsonPath("$.copied").value(0));

        assertThat(jdbc.queryForObject("SELECT limit_amount FROM budgets WHERE id = ?", String.class, id))
                .isEqualTo("5000.00");
    }

    // ---------- yardımcılar ----------

    private long create(long userId, String body) throws Exception {
        return json(as(userId, post("/api/budgets"), body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private long expense(long userId, long categoryId, String amount, String date) throws Exception {
        return json(as(userId, post("/api/transactions"), """
                {"type":"EXPENSE","categoryId":%d,"amount":"%s","transactionDate":"%s"}"""
                .formatted(categoryId, amount, date))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
