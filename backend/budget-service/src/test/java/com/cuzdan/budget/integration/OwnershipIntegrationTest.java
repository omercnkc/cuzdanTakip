package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Sahiplik (plan §9.2): başka kullanıcının kaydı "yok" gibi davranır → 404 (403 değil; kaydın varlığı
 * sızdırılmaz). Her senaryoda B'nin isteğinden sonra A'nın verisinin değişmediği DB'den doğrulanır.
 */
class OwnershipIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_A = 2001L;
    private static final long USER_B = 2002L;

    private long transactionOfA;
    private long categoryOfA;

    @BeforeEach
    void seed() throws Exception {
        categoryOfA = createId(USER_A, post("/api/categories"),
                "{\"name\":\"Kahve\",\"type\":\"EXPENSE\",\"icon\":\"bi-cup\",\"color\":\"#6B4F3A\"}");
        transactionOfA = createId(USER_A, post("/api/transactions"), """
                {"type":"EXPENSE","categoryId":%d,"amount":"45.00","transactionDate":"2026-12-01","description":"Latte"}"""
                .formatted(categoryOfA));
    }

    // ---------- işlemler ----------

    @Test
    void baskasininIslemiOkunamaz() throws Exception {
        as(USER_B, get("/api/transactions/" + transactionOfA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TRANSACTION_NOT_FOUND"));
    }

    @Test
    void baskasininIslemiGuncellenemez() throws Exception {
        as(USER_B, put("/api/transactions/" + transactionOfA), """
                {"type":"EXPENSE","categoryId":%d,"amount":"1.00","transactionDate":"2026-12-01"}""".formatted(GROCERY))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT amount FROM transactions WHERE id = ?", String.class, transactionOfA))
                .isEqualTo("45.00");
    }

    @Test
    void baskasininIslemiSilinemez() throws Exception {
        as(USER_B, delete("/api/transactions/" + transactionOfA)).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT deleted_at IS NULL FROM transactions WHERE id = ?", Boolean.class,
                transactionOfA)).isTrue();
    }

    @Test
    void listeYalnizcaKendiKayitlariniVeToplamlariniIcerir() throws Exception {
        as(USER_B, get("/api/transactions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0))
                .andExpect(jsonPath("$.totals.count").value(0));
        as(USER_A, get("/api/transactions"))
                .andExpect(jsonPath("$.page.content[0].id").value(transactionOfA))
                .andExpect(jsonPath("$.totals.count").value(1));
    }

    @Test
    void silinenIslemSahibiIcinDe404() throws Exception {
        as(USER_A, delete("/api/transactions/" + transactionOfA)).andExpect(status().isNoContent());

        as(USER_A, get("/api/transactions/" + transactionOfA)).andExpect(status().isNotFound());
        as(USER_A, delete("/api/transactions/" + transactionOfA)).andExpect(status().isNotFound());
    }

    // ---------- kategoriler ----------

    @Test
    void baskasininKategorisiIleIslemEklenemez() throws Exception {
        as(USER_B, post("/api/transactions"), """
                {"type":"EXPENSE","categoryId":%d,"amount":"10.00","transactionDate":"2026-12-01"}""".formatted(categoryOfA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("CATEGORY_NOT_FOUND"));
    }

    @Test
    void baskasininKategorisiGorunmezDegistirilemezSilinemez() throws Exception {
        as(USER_B, get("/api/categories?type=EXPENSE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + categoryOfA + ")]").isEmpty());
        as(USER_B, put("/api/categories/" + categoryOfA), "{\"name\":\"Çay\",\"icon\":\"bi-cup\",\"color\":\"#000000\"}")
                .andExpect(status().isNotFound());
        as(USER_B, delete("/api/categories/" + categoryOfA)).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT name FROM categories WHERE id = ?", String.class, categoryOfA))
                .isEqualTo("Kahve");
    }

    @Test
    void sistemKategorisiKullaniciTarafindanDegistirilemez() throws Exception {
        as(USER_A, put("/api/categories/" + GROCERY), "{\"name\":\"Bakkal\",\"icon\":\"bi-cart\",\"color\":\"#000000\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SYSTEM_CATEGORY_READ_ONLY"));
        as(USER_A, delete("/api/categories/" + GROCERY)).andExpect(status().isForbidden());
    }

    @Test
    void ayniAdliKategoriFarkliKullanicilardaSerbest() throws Exception {
        as(USER_B, post("/api/categories"), "{\"name\":\"kahve\",\"type\":\"EXPENSE\",\"icon\":\"bi-cup\",\"color\":\"#6B4F3A\"}")
                .andExpect(status().isCreated());
        as(USER_A, post("/api/categories"), "{\"name\":\"KAHVE\",\"type\":\"EXPENSE\",\"icon\":\"bi-cup\",\"color\":\"#6B4F3A\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CATEGORY_NAME_EXISTS"));
    }

    @Test
    void kullaniciAdminUcNoktasinaErisemez() throws Exception {
        as(USER_A, get("/api/admin/categories")).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/categories").header("Authorization", bearer(1L, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(SYSTEM_CATEGORY_COUNT));
    }

    /**
     * Gizlilik kuralı (plan §13.2, Faz 7 "bitti sayılır"): ADMIN rolü de yalnızca kendi kayıtlarını görür. Sahiplik
     * her sorguda token'daki userId ile süzülür; rol bu süzgeci kaldırmaz.
     */
    @Test
    void adminDeBaskasininFinansalVerisineErisemez() throws Exception {
        String admin = bearer(1L, "ADMIN");

        mvc.perform(get("/api/transactions/" + transactionOfA).header("Authorization", admin))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/transactions").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
        // userId parametresi diye bir şey yok: verilse de yok sayılır, liste yine admin'in kendi kayıtlarıdır
        mvc.perform(get("/api/transactions").param("userId", String.valueOf(USER_A)).header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mvc.perform(get("/api/categories").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + categoryOfA + ")]").isEmpty());
    }

    // ---------- yardımcılar ----------

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header("Authorization", bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        return as(userId, request.contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long createId(long userId, MockHttpServletRequestBuilder request, String body) throws Exception {
        String response = as(userId, request, body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json(response).get("id").asLong();
    }
}
