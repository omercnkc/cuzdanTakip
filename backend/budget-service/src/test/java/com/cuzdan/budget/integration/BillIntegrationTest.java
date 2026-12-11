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
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Fatura uç noktaları gerçek güvenlik zinciri, MySQL şeması (V4 dahil) ve JSON biçimiyle (3.4).
 * "Bugün" gerçek saatten gelir; tarihler buna göre kurulur.
 */
class BillIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_A = 7001L;
    private static final long USER_B = 7002L;

    private LocalDate today;

    @BeforeEach
    void setUp() {
        today = TimeConfig.today(Clock.systemUTC());
    }

    @Test
    void olusturGuncelleSil() throws Exception {
        long id = create(USER_A, body("Elektrik", "845.5", today.plusDays(9), "MONTHLY"));

        as(USER_A, get("/api/bills/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Elektrik"))
                .andExpect(jsonPath("$.amount").value(845.50))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.recurrence").value("MONTHLY"))
                .andExpect(jsonPath("$.dueDay").value(today.plusDays(9).getDayOfMonth()))
                .andExpect(jsonPath("$.category.id").value(BILL))
                .andExpect(jsonPath("$.paidDate").isEmpty());

        // Son ödeme tarihi geçmişe çekilince durum hemen OVERDUE olur
        as(USER_A, put("/api/bills/" + id), body("Elektrik", "900", today.minusDays(1), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OVERDUE"))
                .andExpect(jsonPath("$.recurrence").value("NONE"));

        as(USER_A, delete("/api/bills/" + id)).andExpect(status().isNoContent());
        as(USER_A, get("/api/bills/" + id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BILL_NOT_FOUND"));
    }

    @Test
    void aylikFaturaOdemesiGiderKaydiVeSonrakiAy() throws Exception {
        LocalDate due = today.plusDays(3);
        long id = create(USER_A, body("İnternet", "399.90", due, "MONTHLY"));

        JsonNode paid = json(as(USER_A, post("/api/bills/" + id + "/pay"),
                "{\"paidAmount\":\"410.00\",\"paymentMethod\":\"CARD\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bill.status").value("PAID"))
                .andExpect(jsonPath("$.bill.paidAmount").value(410.00))
                .andExpect(jsonPath("$.bill.amount").value(399.90))
                .andExpect(jsonPath("$.bill.paidDate").value(today.toString()))
                .andExpect(jsonPath("$.nextBill.status").value("PENDING"))
                .andExpect(jsonPath("$.nextBill.amount").value(399.90))
                .andReturn().getResponse().getContentAsString());
        long transactionId = paid.get("transactionId").asLong();
        long nextId = paid.get("nextBill").get("id").asLong();

        // Gider kaydı: source = BILL, fatura id'sine bağlı, düzenlenebilir
        as(USER_A, get("/api/transactions/" + transactionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("EXPENSE"))
                .andExpect(jsonPath("$.amount").value(410.00))
                .andExpect(jsonPath("$.source").value("BILL"))
                .andExpect(jsonPath("$.sourceRefId").value(id))
                .andExpect(jsonPath("$.description").value("İnternet"))
                .andExpect(jsonPath("$.paymentMethod").value("CARD"))
                .andExpect(jsonPath("$.editable").value(true));

        Map<String, Object> row = jdbc.queryForMap(
                "SELECT status, paid_transaction_id, paid_amount FROM bills WHERE id = ?", id);
        assertThat(row.get("status")).isEqualTo("PAID");
        assertThat(((Number) row.get("paid_transaction_id")).longValue()).isEqualTo(transactionId);

        // Sonraki ay: aynı çapa günü
        Map<String, Object> next = jdbc.queryForMap(
                "SELECT due_date, due_day, status, name, user_id FROM bills WHERE id = ?", nextId);
        assertThat(next.get("due_date").toString()).isEqualTo(nextDue(due).toString());
        assertThat(next.get("due_day")).isEqualTo(due.getDayOfMonth());
        assertThat(next.get("status")).isEqualTo("PENDING");
        assertThat(((Number) next.get("user_id")).longValue()).isEqualTo(USER_A);
    }

    @Test
    void ayinSonGunuCapasiAylarBoyuncaKorunur() throws Exception {
        // 31 Ocak → 28 Şubat → 31 Mart: her fatura bir öncekinin ödenmesiyle açılır
        long id = create(USER_A, body("Kart", "100", LocalDate.parse("2027-01-31"), "MONTHLY"));
        StringBuilder chain = new StringBuilder("2027-01-31");
        for (int i = 0; i < 3; i++) {
            JsonNode paid = json(as(USER_A, post("/api/bills/" + id + "/pay"), "{}")
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            id = paid.get("nextBill").get("id").asLong();
            chain.append(" → ").append(paid.get("nextBill").get("dueDate").asString());
        }
        assertThat(chain).hasToString("2027-01-31 → 2027-02-28 → 2027-03-31 → 2027-04-30");
    }

    @Test
    void gövdesizOdemeVeTekrarOdeme() throws Exception {
        long id = create(USER_A, body("Su", "120", today.minusDays(2), null));

        mvc.perform(post("/api/bills/" + id + "/pay").header("Authorization", bearer(USER_A)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.bill.paidAmount").value(120.00))
                .andExpect(jsonPath("$.nextBill").isEmpty());

        as(USER_A, post("/api/bills/" + id + "/pay"), "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("BILL_ALREADY_PAID"));
        as(USER_A, put("/api/bills/" + id), body("Su", "130", today, null))
                .andExpect(status().isConflict());

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transactions WHERE source = 'BILL' AND source_ref_id = ?",
                Integer.class, id)).isEqualTo(1);
    }

    @Test
    void odenmisFaturaSilinceGiderKaydiKalir() throws Exception {
        long id = create(USER_A, body("Doğalgaz", "600", today, null));
        long transactionId = json(as(USER_A, post("/api/bills/" + id + "/pay"), "{}")
                .andReturn().getResponse().getContentAsString()).get("transactionId").asLong();

        as(USER_A, delete("/api/bills/" + id)).andExpect(status().isNoContent());

        as(USER_A, get("/api/transactions/" + transactionId)).andExpect(status().isOk());
    }

    @Test
    void odemeDogrulamasi() throws Exception {
        long id = create(USER_A, body("Su", "120", today, null));

        as(USER_A, post("/api/bills/" + id + "/pay"), "{\"paidDate\":\"" + today.plusDays(1) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("BILL_PAID_DATE_IN_FUTURE"));
        as(USER_A, post("/api/bills/" + id + "/pay"), "{\"paidAmount\":\"0\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        as(USER_A, post("/api/bills/" + id + "/pay"), "{\"paymentMethod\":\"CHEQUE\"}")
                .andExpect(status().isBadRequest());

        assertThat(jdbc.queryForObject("SELECT status FROM bills WHERE id = ?", String.class, id)).isEqualTo("PENDING");
    }

    @Test
    void listeDurumTarihSayfaVeSiralama() throws Exception {
        create(USER_A, body("A-geç", "10", today.minusDays(5), null));
        create(USER_A, body("B-yakın", "20", today.plusDays(2), null));
        create(USER_A, body("C-uzak", "30", today.plusDays(40), null));
        long paid = create(USER_A, body("D-ödenen", "40", today.plusDays(1), null));
        as(USER_A, post("/api/bills/" + paid + "/pay"), "{}").andExpect(status().isOk());
        create(USER_B, body("Başkasının", "50", today, null));

        as(USER_A, get("/api/bills"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.content[0].name").value("A-geç"))
                .andExpect(jsonPath("$.content[3].name").value("C-uzak"));

        as(USER_A, get("/api/bills").param("status", "OVERDUE"))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("A-geç"));
        as(USER_A, get("/api/bills").param("status", "PAID"))
                .andExpect(jsonPath("$.content[0].id").value(paid));

        as(USER_A, get("/api/bills").param("startDate", today.toString())
                        .param("endDate", today.plusDays(30).toString()))
                .andExpect(jsonPath("$.totalElements").value(2));

        as(USER_A, get("/api/bills").param("sort", "amount,desc").param("size", "2"))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].name").value("D-ödenen"))
                .andExpect(jsonPath("$.totalPages").value(2));

        as(USER_A, get("/api/bills").param("sort", "userId"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT_FIELD"));
        as(USER_A, get("/api/bills").param("status", "CANCELLED")).andExpect(status().isBadRequest());
    }

    @Test
    void dogrulamaVeKategoriKurallari() throws Exception {
        as(USER_A, post("/api/bills"), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.length()").value(4));
        as(USER_A, post("/api/bills"), """
                {"name":"Maaş?","categoryId":%d,"amount":"10","dueDate":"%s"}""".formatted(SALARY, today))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BILL_CATEGORY_NOT_EXPENSE"));
        as(USER_A, post("/api/bills"), body("X", "10", today, "WEEKLY"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void baskasininFaturasinaErisilemez() throws Exception {
        long id = create(USER_A, body("Elektrik", "845.50", today.plusDays(5), null));

        as(USER_B, get("/api/bills/" + id)).andExpect(status().isNotFound());
        as(USER_B, put("/api/bills/" + id), body("Hack", "1", today, null)).andExpect(status().isNotFound());
        as(USER_B, post("/api/bills/" + id + "/pay"), "{}").andExpect(status().isNotFound());
        as(USER_B, delete("/api/bills/" + id)).andExpect(status().isNotFound());
        as(USER_B, get("/api/bills")).andExpect(jsonPath("$.totalElements").value(0));

        assertThat(jdbc.queryForObject("SELECT CONCAT(name, '|', amount, '|', status) FROM bills WHERE id = ?",
                String.class, id)).isEqualTo("Elektrik|845.50|PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transactions", Integer.class)).isZero();
    }

    @Test
    void v4SemaKisitlari() {
        // due_day son ödeme gününden küçük olamaz; ödenmiş faturada ödenen tutar zorunlu
        assertCheckViolated("ck_bills_due_day", () -> jdbc.update("""
                INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, created_at, updated_at)
                VALUES (?, ?, 'X', 10, '2027-01-31', 30, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER_A, BILL));
        assertCheckViolated("ck_bills_due_day", () -> jdbc.update("""
                INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, created_at, updated_at)
                VALUES (?, ?, 'X', 10, '2027-01-15', 32, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER_A, BILL));
        // Şubat'ın son günü, çapa 31: geçerli
        jdbc.update("""
                INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, created_at, updated_at)
                VALUES (?, ?, 'X', 10, '2027-02-28', 31, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER_A, BILL);

        jdbc.update("""
                INSERT INTO transactions (user_id, category_id, type, amount, currency, transaction_date, source,
                    source_ref_id, created_at, updated_at)
                VALUES (?, ?, 'EXPENSE', 10, 'TRY', '2027-02-27', 'BILL', 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                USER_A, BILL);
        long tx = jdbc.queryForObject("SELECT MAX(id) FROM transactions", Long.class);
        assertCheckViolated("ck_bills_paid_consistency", () -> jdbc.update("""
                INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, status, paid_date,
                    paid_transaction_id, created_at, updated_at)
                VALUES (?, ?, 'X', 10, '2027-02-28', 28, 'PAID', '2027-02-27', ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                USER_A, BILL, tx));
    }

    // ---------- yardımcılar ----------

    private static LocalDate nextDue(LocalDate due) {
        var month = java.time.YearMonth.from(due).plusMonths(1);
        return month.atDay(Math.min(due.getDayOfMonth(), month.lengthOfMonth()));
    }

    private long create(long userId, String body) throws Exception {
        return json(as(userId, post("/api/bills"), body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private static String body(String name, String amount, LocalDate dueDate, String recurrence) {
        return """
                {"name":"%s","categoryId":%d,"amount":"%s","dueDate":"%s"%s}"""
                .formatted(name, BILL, amount, dueDate,
                        recurrence == null ? "" : ",\"recurrence\":\"" + recurrence + "\"");
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
