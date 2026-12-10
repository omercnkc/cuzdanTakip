package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Doğrulama hataları uçtan uca: istek gövdesi (Bean Validation), sorgu parametreleri, alanlar arası kurallar
 * (servis) ve iş kuralları. Hata gövdesinin biçimi (code + Türkçe mesaj + validationErrors) ve geçersiz
 * isteklerin veritabanına hiçbir şey yazmadığı kontrol edilir.
 */
class ValidationIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 3001L;

    @AfterEach
    void hicbirSeyYazilmadi() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transactions WHERE source = 'MANUAL'", Integer.class))
                .as("geçersiz istekler kayıt oluşturmamalı").isZero();
    }

    // ---------- işlem gövdesi ----------

    @Test
    void bosGovdeTumZorunluAlanlariListeler() throws Exception {
        postTransaction("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.message").value("İstek doğrulanamadı"))
                .andExpect(jsonPath("$.validationErrors[*].field")
                        .value(hasItems("type", "categoryId", "amount", "transactionDate")))
                .andExpect(jsonPath("$.validationErrors[*].message").value(hasItem("Tutar girilmeli")));
    }

    @ParameterizedTest(name = "amount={0}")
    @CsvSource(delimiter = '|', value = {
            "\"0\"        | Tutar 0'dan büyük olmalı",
            "\"-5.00\"    | Tutar 0'dan büyük olmalı",
            "\"12.345\"   | Tutar en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı",
            "\"99999999999999.00\" | Tutar en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı"
    })
    void gecersizTutar(String amount, String message) throws Exception {
        postTransaction("""
                {"type":"EXPENSE","categoryId":%d,"amount":%s,"transactionDate":"2026-12-01"}""".formatted(GROCERY, amount))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[0].field").value("amount"))
                .andExpect(jsonPath("$.validationErrors[0].message").value(message));
    }

    @Test
    void cokUzunAciklama() throws Exception {
        postTransaction("""
                {"type":"EXPENSE","categoryId":%d,"amount":"1.00","transactionDate":"2026-12-01","description":"%s"}"""
                .formatted(GROCERY, "a".repeat(256)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[0].message").value("Açıklama en fazla 255 karakter olabilir"));
    }

    @Test
    void okunamayanGovde400() throws Exception {
        postTransaction("{\"type\":\"EXPENSE\",")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void kategoriTipiIleIslemTipiUyusmali() throws Exception {
        postTransaction("""
                {"type":"INCOME","categoryId":%d,"amount":"1.00","transactionDate":"2026-12-01"}""".formatted(GROCERY))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("CATEGORY_TYPE_MISMATCH"));
    }

    @Test
    void otomatikKayitDuzenlenemez() throws Exception {
        jdbc.update("""
                INSERT INTO transactions (user_id, category_id, type, amount, transaction_date, source, source_ref_id,
                    created_at, updated_at)
                VALUES (?, ?, 'EXPENSE', 300.00, '2026-12-07', 'GROUP', 555, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                USER, GROUP_EXPENSE);
        Long id = jdbc.queryForObject("SELECT id FROM transactions WHERE user_id = ?", Long.class, USER);

        mvc.perform(put("/api/transactions/" + id).header("Authorization", bearer(USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"EXPENSE","categoryId":%d,"amount":"1.00","transactionDate":"2026-12-07"}"""
                                .formatted(GROUP_EXPENSE)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_EDITABLE"))
                .andExpect(jsonPath("$.message").value(containsString("grup harcaması")));
        assertThat(jdbc.queryForObject("SELECT amount FROM transactions WHERE id = ?", String.class, id)).isEqualTo("300.00");
        jdbc.update("DELETE FROM transactions WHERE id = ?", id);
    }

    // ---------- kategori gövdesi ----------

    @Test
    void gecersizKategoriAlanlari() throws Exception {
        mvc.perform(post("/api/categories").header("Authorization", bearer(USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \",\"type\":\"EXPENSE\",\"icon\":\"bi-cup\",\"color\":\"kirmizi\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[*].field").value(hasItems("name", "color")));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE user_id = ?", Integer.class, USER)).isZero();
    }

    // ---------- liste sorgu parametreleri ----------

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
            "type=TRANSFER                                  | VALIDATION_FAILED",
            "startDate=2026-13-01                           | VALIDATION_FAILED",
            "categoryIds=abc                                | VALIDATION_FAILED",
            "categoryIds=0                                  | VALIDATION_FAILED",
            "minAmount=-1                                   | VALIDATION_FAILED",
            "startDate=2026-12-31&endDate=2026-01-01        | FILTER_INVALID_DATE_RANGE",
            "startDate=2024-01-01&endDate=2026-12-31        | FILTER_DATE_RANGE_TOO_LONG",
            "minAmount=500&maxAmount=100                    | FILTER_INVALID_AMOUNT_RANGE",
            "sort=userId,asc                                | INVALID_SORT_FIELD",
            "sort=description                               | INVALID_SORT_FIELD"
    })
    void gecersizFiltre400(String query, String code) throws Exception {
        mvc.perform(get("/api/transactions?" + query).header("Authorization", bearer(USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void tipDonusumuHatasindaTeknikMesajSizmaz() throws Exception {
        mvc.perform(get("/api/transactions?type=TRANSFER").header("Authorization", bearer(USER)))
                .andExpect(jsonPath("$.validationErrors[0].field").value("type"))
                .andExpect(jsonPath("$.validationErrors[0].message").value("Geçersiz değer"));
    }

    @Test
    void sayisalOlmayanYolParametresi() throws Exception {
        mvc.perform(get("/api/transactions/abc").header("Authorization", bearer(USER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    private ResultActions postTransaction(String body) throws Exception {
        return mvc.perform(post("/api/transactions").header("Authorization", bearer(USER))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
