package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

/**
 * Dashboard'daki groupSummary (S3): gerçek Feign istemcisi (HTTP), gerçek Redis önbelleği ve sahte group-service.
 * group-service kapalı ya da yavaşken dashboard'un yine açıldığı ve grup özetinin önbelleğe girmediği doğrulanır.
 */
class DashboardGroupSummaryIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 9401L;

    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    private Clock clock;

    @Test
    void grupOzetiGroupServicetenGelir_istekInternalAnahtarVeCorrelationIdTasir() throws Exception {
        groupService.summary(USER, "150.25", "40.00", 3);

        JsonNode summary = summary();

        assertThat(summary.at("/groupSummary/totalOwed").decimalValue()).isEqualByComparingTo("150.25");
        assertThat(summary.at("/groupSummary/totalReceivable").decimalValue()).isEqualByComparingTo("40.00");
        assertThat(summary.at("/groupSummary/groupCount").asInt()).isEqualTo(3);
        assertThat(groupService.lastHeaders())
                .containsEntry("x-internal-api-key", "test-internal-key")
                .containsKey("x-correlation-id");
    }

    @Test
    void grubuOlmayanKullaniciSifirlarGorur() throws Exception {
        JsonNode summary = summary();

        assertThat(summary.at("/groupSummary/groupCount").asInt()).isZero();
        assertThat(summary.at("/groupSummary/totalOwed").decimalValue()).isZero();
    }

    @Test
    void groupServiceKapaliysaDashboardYineAcilir_groupSummaryNull() throws Exception {
        transaction("INCOME", SALARY, "1000.00");
        groupService.failWith(503);

        JsonNode summary = summary();

        assertThat(summary.get("groupSummary").isNull()).isTrue();
        assertThat(summary.get("totalIncome").decimalValue()).isEqualByComparingTo("1000.00");
        assertThat(groupService.hits()).isEqualTo(2); // ilk deneme + 1 yeniden deneme
    }

    @Test
    void groupServiceYavassaZamanAsimindanSonraNull() throws Exception {
        groupService.delay(Duration.ofSeconds(5)); // read-timeout testte 500 ms; geniş pay yük altında da kararlı

        long start = System.nanoTime();
        JsonNode summary = summary();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(summary.get("groupSummary").isNull()).isTrue();
        assertThat(elapsedMs).isLessThan(3000); // 2 × 500 ms + bekleme; sunucunun 5 sn'sini beklemez
    }

    @Test
    void grupOzetiOnbellegeGirmez_kisiselKisimOnbellektenGelir() throws Exception {
        groupService.summary(USER, "10.00", "0.00", 1);
        assertThat(summary().at("/groupSummary/totalOwed").decimalValue()).isEqualByComparingTo("10.00");

        // Grup tarafı değişti, budget verisi değişmedi: dashboard önbellekte ama grup özeti güncel gelmeli
        groupService.summary(USER, "75.50", "0.00", 1);
        assertThat(summary().at("/groupSummary/totalOwed").decimalValue()).isEqualByComparingTo("75.50");

        // group-service çöktü: null döner; düzelince bir sonraki istekte (10 dk beklemeden) özet yine gelir
        groupService.failWith(500);
        assertThat(summary().get("groupSummary").isNull()).isTrue();
        groupService.failWith(0);
        assertThat(summary().at("/groupSummary/totalOwed").decimalValue()).isEqualByComparingTo("75.50");

        // Redis'teki dashboard kaydı tek ve grup özetsiz
        var keys = redis.keys("budget:dashboard:" + USER + ":*");
        assertThat(keys).hasSize(1);
        assertThat(redis.opsForValue().get(keys.iterator().next())).contains("\"groupSummary\":null");
    }

    @Test
    void devreAcilincaGroupServiceeIstekGitmez_dashboardYineAcilir() throws Exception {
        groupService.failWith(500);
        // 3 istek × 2 deneme planı; 5. hatada (en az 5 çağrı, oran %100) devre açılır
        for (int i = 0; i < 3; i++) {
            assertThat(summary().get("groupSummary").isNull()).isTrue();
        }
        assertThat(groupServiceCircuitBreaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(groupService.hits()).isEqualTo(5);

        groupService.reset(); // group-service düzeldi ama devre hâlâ açık (30 sn)
        assertThat(summary().get("groupSummary").isNull()).isTrue();
        assertThat(groupService.hits()).isZero();
    }

    // ---------- yardımcılar ----------

    private JsonNode summary() throws Exception {
        return json(mvc.perform(get("/api/dashboard/summary").header(HttpHeaders.AUTHORIZATION, bearer(USER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private void transaction(String type, long categoryId, String amount) throws Exception {
        mvc.perform(post("/api/transactions").header(HttpHeaders.AUTHORIZATION, bearer(USER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type":"%s","categoryId":%d,"amount":"%s","transactionDate":"%s"}"""
                                .formatted(type, categoryId, amount, TimeConfig.today(clock))))
                .andExpect(status().isCreated());
    }
}
