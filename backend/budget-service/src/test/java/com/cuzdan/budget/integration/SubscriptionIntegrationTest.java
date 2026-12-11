package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Abonelik uç noktaları gerçek güvenlik zinciri, MySQL şeması ve JSON biçimiyle (3.3).
 * "Bugün" gerçek saatten gelir; tarihler buna göre kurulur.
 */
class SubscriptionIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_A = 6001L;
    private static final long USER_B = 6002L;

    private LocalDate today;

    @BeforeEach
    void setUp() {
        today = TimeConfig.today(Clock.systemUTC());
    }

    @Test
    void olusturListeleGuncelleSil() throws Exception {
        LocalDate start = today.plusDays(5);
        long id = create(USER_A, body("Netflix", "229.99", "MONTHLY", start, null));

        as(USER_A, get("/api/subscriptions/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Netflix"))
                .andExpect(jsonPath("$.amount").value(229.99))
                .andExpect(jsonPath("$.currency").value("TRY"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.nextBillingDate").value(start.toString()))
                .andExpect(jsonPath("$.reminderDaysBefore").value(3))
                .andExpect(jsonPath("$.autoCreateExpense").value(true))
                .andExpect(jsonPath("$.category.id").value(BILL))
                .andExpect(jsonPath("$.monthlyCost").value(229.99));

        as(USER_A, put("/api/subscriptions/" + id), body("Netflix 4K", "299.99", "YEARLY", start, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Netflix 4K"))
                .andExpect(jsonPath("$.billingCycle").value("YEARLY"))
                .andExpect(jsonPath("$.monthlyCost").value(25.00));

        as(USER_A, delete("/api/subscriptions/" + id)).andExpect(status().isNoContent());
        as(USER_A, get("/api/subscriptions/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_NOT_FOUND"));
    }

    @Test
    void gecmisteBaslayanAbonelikGeriyeDonukUcretlendirilmez() throws Exception {
        long id = create(USER_A, body("Spor", "500", "MONTHLY", today.minusMonths(3), null));

        LocalDate next = LocalDate.parse(json(as(USER_A, get("/api/subscriptions/" + id))
                .andReturn().getResponse().getContentAsString()).get("nextBillingDate").asString());
        assertThat(next).isAfterOrEqualTo(today).isBefore(today.plusMonths(1).plusDays(1));
    }

    @Test
    void listeToplamlariYalnizcaAktifAboneliklerden() throws Exception {
        create(USER_A, body("Aylık", "100", "MONTHLY", today.plusDays(1), null));
        create(USER_A, body("Haftalık", "100", "WEEKLY", today.plusDays(2), null));
        long paused = create(USER_A, body("Durdurulan", "999", "MONTHLY", today.plusDays(3), null));
        as(USER_A, patch("/api/subscriptions/" + paused + "/status"), "{\"status\":\"PAUSED\"}")
                .andExpect(status().isOk());
        create(USER_B, body("Başkasının", "50", "MONTHLY", today.plusDays(1), null));

        // Yıllık: 1200 + 5200 = 6400; aylık: 533,33
        as(USER_A, get("/api/subscriptions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.items[0].name").value("Aylık"))
                .andExpect(jsonPath("$.activeCount").value(2))
                .andExpect(jsonPath("$.yearlyTotal").value(6400.00))
                .andExpect(jsonPath("$.monthlyTotal").value(533.33));

        as(USER_A, get("/api/subscriptions").param("status", "PAUSED"))
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].id").value(paused))
                .andExpect(jsonPath("$.yearlyTotal").value(6400.00));
    }

    @Test
    void yaklasanYenilemeler() throws Exception {
        long soon = create(USER_A, body("Yakın", "10", "MONTHLY", today.plusDays(2), null));
        long sooner = create(USER_A, body("Daha yakın", "10", "MONTHLY", today, null));
        create(USER_A, body("Uzak", "10", "YEARLY", today.plusDays(40), null));
        long paused = create(USER_A, body("Durdurulan", "10", "MONTHLY", today.plusDays(1), null));
        as(USER_A, patch("/api/subscriptions/" + paused + "/status"), "{\"status\":\"PAUSED\"}");
        // Bitişi sıradaki ödemeden önce: o ödeme olmayacak, gösterilmez
        jdbc.update("""
                INSERT INTO subscriptions (user_id, category_id, name, amount, billing_cycle, start_date,
                    next_billing_date, end_date, created_at, updated_at)
                VALUES (?, ?, 'Biten', 10, 'MONTHLY', ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                USER_A, BILL, today.minusMonths(1), today.plusDays(3), today.plusDays(1));

        as(USER_A, get("/api/subscriptions/upcoming").param("days", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(sooner))
                .andExpect(jsonPath("$[1].id").value(soon));

        as(USER_A, get("/api/subscriptions/upcoming"))   // varsayılan 30 gün
                .andExpect(jsonPath("$.length()").value(2));
        as(USER_A, get("/api/subscriptions/upcoming").param("days", "60"))
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void yaklasanGunSiniri() throws Exception {
        as(USER_A, get("/api/subscriptions/upcoming").param("days", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        as(USER_A, get("/api/subscriptions/upcoming").param("days", "366"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void durumGecisleri() throws Exception {
        long id = create(USER_A, body("Spotify", "59.99", "MONTHLY", today.plusDays(3), null));
        String path = "/api/subscriptions/" + id + "/status";

        as(USER_A, patch(path), "{\"status\":\"PAUSED\"}").andExpect(jsonPath("$.status").value("PAUSED"));
        as(USER_A, patch(path), "{\"status\":\"PAUSED\"}").andExpect(status().isOk());
        as(USER_A, patch(path), "{\"status\":\"ACTIVE\"}").andExpect(jsonPath("$.status").value("ACTIVE"));
        as(USER_A, patch(path), "{\"status\":\"CANCELLED\"}").andExpect(jsonPath("$.status").value("CANCELLED"));

        as(USER_A, patch(path), "{\"status\":\"ACTIVE\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_CANCELLED"));
        as(USER_A, put("/api/subscriptions/" + id), body("Spotify", "69.99", "MONTHLY", today.plusDays(3), null))
                .andExpect(status().isConflict());
        as(USER_A, patch(path), "{\"status\":\"FOO\"}").andExpect(status().isBadRequest());
        as(USER_A, patch(path), "{}").andExpect(status().isBadRequest());

        // İptal edilmiş abonelik yine de silinebilir
        as(USER_A, delete("/api/subscriptions/" + id)).andExpect(status().isNoContent());
    }

    @Test
    void bitisTarihiGecmisAbonelikDevamEttirilemez() throws Exception {
        long id = create(USER_A, body("Dergi", "40", "MONTHLY", today.minusMonths(2), today.plusDays(1)));
        as(USER_A, patch("/api/subscriptions/" + id + "/status"), "{\"status\":\"PAUSED\"}");
        jdbc.update("UPDATE subscriptions SET end_date = ? WHERE id = ?", today.minusDays(1), id);

        as(USER_A, patch("/api/subscriptions/" + id + "/status"), "{\"status\":\"ACTIVE\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_ENDED"));
    }

    @Test
    void dogrulamaHatalari() throws Exception {
        as(USER_A, post("/api/subscriptions"), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.validationErrors.length()").value(5));

        as(USER_A, post("/api/subscriptions"), """
                {"name":"X","categoryId":%d,"amount":"10.999","billingCycle":"MONTHLY","startDate":"%s",
                 "reminderDaysBefore":31}""".formatted(BILL, today))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.length()").value(2));

        as(USER_A, post("/api/subscriptions"), body("X", "10", "MONTHLY", today, today.minusDays(1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_END_BEFORE_START"));

        as(USER_A, post("/api/subscriptions"), body("X", "10", "DAILY", today, null))
                .andExpect(status().isBadRequest());
    }

    @Test
    void kategoriKurallari() throws Exception {
        as(USER_A, post("/api/subscriptions"), bodyWithCategory(SALARY))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("SUBSCRIPTION_CATEGORY_NOT_EXPENSE"));

        long categoryOfB = json(as(USER_B, post("/api/categories"),
                "{\"name\":\"Gizli\",\"type\":\"EXPENSE\",\"icon\":\"bi-tag\",\"color\":\"#111111\"}")
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        as(USER_A, post("/api/subscriptions"), bodyWithCategory(categoryOfB))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void kullanilanKategoriSilinmezPasiflesir() throws Exception {
        long category = json(as(USER_A, post("/api/categories"),
                "{\"name\":\"Yayın\",\"type\":\"EXPENSE\",\"icon\":\"bi-tv\",\"color\":\"#E50914\"}")
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        create(USER_A, bodyWithCategory(category));

        as(USER_A, delete("/api/categories/" + category))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DEACTIVATED"));
    }

    @Test
    void baskasininAboneliginiGoremezDegistiremez() throws Exception {
        long id = create(USER_A, body("Netflix", "229.99", "MONTHLY", today.plusDays(5), null));

        as(USER_B, get("/api/subscriptions/" + id)).andExpect(status().isNotFound());
        as(USER_B, put("/api/subscriptions/" + id), body("Hack", "1", "MONTHLY", today, null))
                .andExpect(status().isNotFound());
        as(USER_B, patch("/api/subscriptions/" + id + "/status"), "{\"status\":\"CANCELLED\"}")
                .andExpect(status().isNotFound());
        as(USER_B, delete("/api/subscriptions/" + id)).andExpect(status().isNotFound());
        as(USER_B, get("/api/subscriptions")).andExpect(jsonPath("$.items.length()").value(0));

        assertThat(jdbc.queryForObject("SELECT CONCAT(name, '|', amount, '|', status) FROM subscriptions WHERE id = ?",
                String.class, id)).isEqualTo("Netflix|229.99|ACTIVE");
    }

    @Test
    void tokenOlmadan401() throws Exception {
        mvc.perform(get("/api/subscriptions")).andExpect(status().isUnauthorized());
    }

    // ---------- yardımcılar ----------

    private long create(long userId, String body) throws Exception {
        String response = as(userId, post("/api/subscriptions"), body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json(response).get("id").asLong();
    }

    private static String body(String name, String amount, String cycle, LocalDate start, LocalDate end) {
        return """
                {"name":"%s","categoryId":%d,"amount":"%s","billingCycle":"%s","startDate":"%s"%s}"""
                .formatted(name, BILL, amount, cycle, start, end == null ? "" : ",\"endDate\":\"" + end + "\"");
    }

    private String bodyWithCategory(long categoryId) {
        return """
                {"name":"Netflix","categoryId":%d,"amount":"229.99","billingCycle":"MONTHLY","startDate":"%s"}"""
                .formatted(categoryId, today.plusDays(1));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
