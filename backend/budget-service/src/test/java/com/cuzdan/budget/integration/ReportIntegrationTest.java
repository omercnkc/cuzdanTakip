package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.support.MutableClock;
import java.time.LocalDate;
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

/**
 * Rapor uç noktaları gerçek MySQL üzerinde (4.1): GROUP BY sonuçları, boş ay/gün doldurma, silinmiş kayıtların ve
 * başka kullanıcının dışarıda kalması. Toplamlar elle hesaplanan değerlerle karşılaştırılır. Bugün 11 Aralık 2026.
 */
class ReportIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 9201L;
    private static final long OTHER = 9202L;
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

    /**
     * Aralık: Kira 5000 (havale), Market 300 (kart) + 150,50 (yöntemsiz), maaş 30.000. Kasım: Fatura 200, gelir 1000.
     * Dışarıda kalması gerekenler: silinmiş 999 ₺ market, başka kullanıcının 777 ₺ marketi.
     */
    private void seed() throws Exception {
        transaction(USER, "EXPENSE", GROCERY, "300.00", "2026-12-01", "CARD");
        transaction(USER, "EXPENSE", RENT, "5000.00", "2026-12-05", "TRANSFER");
        transaction(USER, "EXPENSE", GROCERY, "150.50", "2026-12-10", null);
        transaction(USER, "INCOME", SALARY, "30000.00", "2026-12-01", "TRANSFER");
        transaction(USER, "EXPENSE", BILL, "200.00", "2026-11-30", "CARD");
        transaction(USER, "INCOME", SALARY, "1000.00", "2026-11-15", null);
        long deleted = transaction(USER, "EXPENSE", GROCERY, "999.00", "2026-12-03", "CASH");
        as(USER, delete("/api/transactions/" + deleted)).andExpect(status().isNoContent());
        transaction(OTHER, "EXPENSE", GROCERY, "777.00", "2026-12-02", "CASH");
    }

    @Test
    void kategoriDagilimiBuyuktenKucugeVeKategoriRenkleriyle() throws Exception {
        seed();

        JsonNode thisMonth = report("/api/reports/category-distribution");
        assertThat(thisMonth.get("keys")).hasToString("[\"%d\",\"%d\"]".formatted(RENT, GROCERY));
        assertThat(thisMonth.get("labels")).hasToString("[\"Kira\",\"Market\"]");
        assertThat(thisMonth.get("series")).hasToString("[5000.0,450.5]");
        assertThat(thisMonth.get("colors")).hasToString("[\"#8b5cf6\",\"#f97316\"]");
        assertThat(thisMonth.get("total")).hasToString("5450.5");
        // Tel üzerinde iki ondalık (BigDecimal ölçeği korunur; test okuyucusu double'a çevirdiği için ham metne bakılır)
        assertThat(as(USER, get("/api/reports/category-distribution")).andReturn().getResponse().getContentAsString())
                .contains("\"series\":[5000.00,450.50]", "\"total\":5450.50");

        JsonNode withNovember = report("/api/reports/category-distribution?startDate=2026-11-01&endDate=2026-12-31");
        assertThat(withNovember.get("labels")).hasToString("[\"Kira\",\"Market\",\"Fatura\"]");
        assertThat(withNovember.get("total")).hasToString("5650.5");

        JsonNode income = report("/api/reports/category-distribution?type=INCOME");
        assertThat(income.get("labels")).hasToString("[\"Maaş\"]");
        assertThat(income.get("series")).hasToString("[30000.0]");
    }

    @Test
    void verisiOlmayanKullanicidaBosGrafik() throws Exception {
        JsonNode empty = report("/api/reports/category-distribution");
        assertThat(empty.get("labels")).isEmpty();
        assertThat(empty.get("series")).isEmpty();
        assertThat(empty.get("colors")).isEmpty();
        assertThat(empty.get("total")).hasToString("0.0");
    }

    @Test
    void aylikTrendBosAylariSifirlaDoldurur() throws Exception {
        seed();

        JsonNode trend = report("/api/reports/monthly-trend?months=3");
        assertThat(trend.get("categories")).hasToString("[\"2026-10\",\"2026-11\",\"2026-12\"]");
        assertThat(trend.at("/series/0/name").asString()).isEqualTo("Gelir");
        assertThat(trend.at("/series/0/data")).hasToString("[0.0,1000.0,30000.0]");
        assertThat(trend.at("/series/1/name").asString()).isEqualTo("Gider");
        assertThat(trend.at("/series/1/data")).hasToString("[0.0,200.0,5450.5]");

        JsonNode year = report("/api/reports/monthly-trend");
        assertThat(year.get("categories")).hasSize(12);
        assertThat(year.at("/categories/0").asString()).isEqualTo("2026-01");
        assertThat(year.at("/categories/11").asString()).isEqualTo("2026-12");
    }

    @Test
    void aylikTrendYilGecisi() throws Exception {
        clock.setToday(LocalDate.parse("2027-02-03"));
        transaction(USER, "EXPENSE", GROCERY, "80.00", "2026-12-31", null);
        transaction(USER, "EXPENSE", GROCERY, "20.00", "2027-01-01", null);

        JsonNode trend = report("/api/reports/monthly-trend?months=3");
        assertThat(trend.get("categories")).hasToString("[\"2026-12\",\"2027-01\",\"2027-02\"]");
        assertThat(trend.at("/series/1/data")).hasToString("[80.0,20.0,0.0]");
    }

    @Test
    void gunlukHarcamaAyinTumGunleriGelecekGunlerNull() throws Exception {
        seed();

        JsonNode december = report("/api/reports/daily-spending");
        assertThat(december.get("categories")).hasSize(31);
        assertThat(december.at("/categories/0").asString()).isEqualTo("2026-12-01");
        JsonNode data = december.at("/series/0/data");
        assertThat(data).hasSize(31);
        assertThat(data.get(0)).hasToString("300.0");
        assertThat(data.get(1)).hasToString("0.0");
        assertThat(data.get(4)).hasToString("5000.0");
        assertThat(data.get(9)).hasToString("150.5");
        assertThat(data.get(10)).hasToString("0.0");   // bugün, harcama yok
        assertThat(data.get(11).isNull()).isTrue();     // yarın
        assertThat(data.get(30).isNull()).isTrue();

        JsonNode november = report("/api/reports/daily-spending?period=2026-11");
        assertThat(november.at("/series/0/data")).hasSize(30);
        assertThat(november.at("/series/0/data/29")).hasToString("200.0");

        JsonNode future = report("/api/reports/daily-spending?period=2027-01");
        assertThat(future.at("/series/0/data/0").isNull()).isTrue();
    }

    @Test
    void butceVsGerceklesenYalnizcaKategoriButceleri() throws Exception {
        seed();
        budget("{\"period\":\"2026-12\",\"limitAmount\":\"10000\"}");
        budget("{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"500\"}".formatted(GROCERY));
        budget("{\"categoryId\":%d,\"period\":\"2026-12\",\"limitAmount\":\"4000\"}".formatted(RENT));

        JsonNode chart = report("/api/reports/budget-vs-actual?period=2026-12");
        assertThat(chart.get("categories")).hasToString("[\"Kira\",\"Market\"]");
        assertThat(chart.at("/series/0/name").asString()).isEqualTo("Limit");
        assertThat(chart.at("/series/0/data")).hasToString("[4000.0,500.0]");
        assertThat(chart.at("/series/1/name").asString()).isEqualTo("Gerçekleşen");
        assertThat(chart.at("/series/1/data")).hasToString("[5000.0,450.5]");

        assertThat(report("/api/reports/budget-vs-actual?period=2027-01").get("categories")).isEmpty();
    }

    @Test
    void abonelikDagilimiAylikMaliyetleYalnizcaAktifler() throws Exception {
        subscription("Netflix", "229.99", "MONTHLY");
        subscription("Spor Salonu", "100.00", "WEEKLY");     // 100 × 52 / 12 = 433,33
        long paused = subscription("Spotify", "59.99", "MONTHLY");
        as(USER, patch("/api/subscriptions/" + paused + "/status"), "{\"status\":\"PAUSED\"}").andExpect(status().isOk());

        JsonNode chart = report("/api/reports/subscriptions-breakdown");
        assertThat(chart.get("labels")).hasToString("[\"Spor Salonu\",\"Netflix\"]");
        assertThat(chart.get("series")).hasToString("[433.33,229.99]");
        assertThat(chart.get("total")).hasToString("663.32");
        assertThat(chart.get("colors")).hasSize(2);
    }

    @Test
    void odemeYontemiDagilimiBelirtilmeyenlerAyriDilim() throws Exception {
        seed();

        JsonNode chart = report("/api/reports/payment-methods");
        assertThat(chart.get("keys")).hasToString("[\"TRANSFER\",\"CARD\",\"NONE\"]");
        assertThat(chart.get("labels")).hasToString("[\"Havale/EFT\",\"Kart\",\"Belirtilmedi\"]");
        assertThat(chart.get("series")).hasToString("[5000.0,300.0,150.5]");
        assertThat(chart.get("colors")).isEmpty();
        assertThat(chart.get("total")).hasToString("5450.5");
    }

    @Test
    void gecersizParametreler400() throws Exception {
        as(USER, get("/api/reports/category-distribution?startDate=2026-12-10&endDate=2026-12-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILTER_INVALID_DATE_RANGE"));
        as(USER, get("/api/reports/payment-methods?startDate=2024-01-01&endDate=2026-12-31"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("FILTER_DATE_RANGE_TOO_LONG"));
        as(USER, get("/api/reports/monthly-trend?months=25")).andExpect(status().isBadRequest());
        as(USER, get("/api/reports/monthly-trend?months=0")).andExpect(status().isBadRequest());
        as(USER, get("/api/reports/daily-spending?period=2026-13")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/reports/category-distribution")).andExpect(status().isUnauthorized());
    }

    // ---------- yardımcılar ----------

    private JsonNode report(String url) throws Exception {
        return json(as(USER, get(url)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private long transaction(long userId, String type, long categoryId, String amount, String date, String method)
            throws Exception {
        String body = """
                {"type":"%s","categoryId":%d,"amount":"%s","transactionDate":"%s","paymentMethod":%s}"""
                .formatted(type, categoryId, amount, date, method == null ? "null" : "\"" + method + "\"");
        return json(as(userId, post("/api/transactions"), body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private void budget(String body) throws Exception {
        as(USER, post("/api/budgets"), body).andExpect(status().isCreated());
    }

    private long subscription(String name, String amount, String cycle) throws Exception {
        String body = """
                {"name":"%s","categoryId":%d,"amount":"%s","billingCycle":"%s","startDate":"2026-12-20"}"""
                .formatted(name, SUBSCRIPTION_CATEGORY, amount, cycle);
        return json(as(USER, post("/api/subscriptions"), body)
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
