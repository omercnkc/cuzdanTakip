package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import tools.jackson.databind.JsonNode;

/**
 * İşlem listesi filtreleri gerçek MySQL'de (Faz 2.5'in Specification'ları, plan §15). Her senaryo dönen
 * kayıtları bilinen kümeyle, toplamları da o kümenin elle hesaplanmış toplamıyla karşılaştırır.
 * Veri seti: A kullanıcısının 7 aktif kaydı + 1 silinmiş kaydı, B kullanıcısının 1 kaydı.
 */
class TransactionFilterIntegrationTest extends AbstractIntegrationTest {

    private static final long USER_A = 1001L;
    private static final long USER_B = 1002L;

    /** Etiket → (id, tip, tutar). Sıra eklenme sırasıdır. */
    private final Map<String, Row> rows = new LinkedHashMap<>();

    private record Row(long id, String type, BigDecimal amount) {
    }

    @BeforeEach
    void seed() {
        insert("t1", USER_A, GROCERY, "EXPENSE", "120.50", "2026-11-03", "Haftalık market", "CARD", "MANUAL", null, false);
        insert("t2", USER_A, GROCERY, "EXPENSE", "80.00", "2026-11-20", "ŞEKER ve un", "CASH", "MANUAL", null, false);
        insert("t3", USER_A, BILL, "EXPENSE", "450.00", "2026-10-15", "Elektrik faturası 150 kWh", "TRANSFER", "MANUAL", null, false);
        insert("t4", USER_A, RENT, "EXPENSE", "15000.00", "2026-12-01", "kira_aralık", "TRANSFER", "MANUAL", null, false);
        insert("t5", USER_A, SALARY, "INCOME", "42000.00", "2026-11-30", "Maaş", "TRANSFER", "MANUAL", null, false);
        insert("t6", USER_A, GROCERY, "EXPENSE", "300.00", "2026-12-05", "%50 indirimli ayakkabı", "CARD", "MANUAL", null, false);
        insert("t7", USER_A, GROUP_EXPENSE, "EXPENSE", "250.00", "2026-12-07", "Grup yemeği", null, "GROUP", 555L, false);
        insert("silinen", USER_A, GROCERY, "EXPENSE", "9999.99", "2026-11-10", "silinen market", "CARD", "MANUAL", null, true);
        insert("b1", USER_B, GROCERY, "EXPENSE", "55.55", "2026-11-05", "B market", "CARD", "MANUAL", null, false);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "''                                                  | t1,t2,t3,t4,t5,t6,t7",
            "type=INCOME                                         | t5",
            "type=EXPENSE                                        | t1,t2,t3,t4,t6,t7",
            "categoryIds=4,5                                     | t1,t2,t3,t6",
            "categoryIds=4&categoryIds=6                         | t1,t2,t4,t6",
            "startDate=2026-11-01&endDate=2026-11-30             | t1,t2,t5",
            "startDate=2026-12-01                                | t4,t6,t7",
            "endDate=2026-10-15                                  | t3",
            "minAmount=120.50&maxAmount=450                      | t1,t3,t6,t7",
            "minAmount=15000                                     | t4,t5",
            "paymentMethod=CARD                                  | t1,t6",
            "source=GROUP                                        | t7",
            "source=MANUAL                                       | t1,t2,t3,t4,t5,t6",
            "q=market                                            | t1",
            "q=şeker                                             | t2",
            "q=KİRA                                              | t4",
            "q=%50                                               | t6",
            "q=_                                                 | t4",
            "q=  yemeği                                          | t7",
            "type=EXPENSE&paymentMethod=TRANSFER&startDate=2026-11-01 | t4",
            "categoryIds=4&q=market&minAmount=1000               | ''"
    })
    void filtreSonucuVeToplamlarBeklenenKumeyleAyni(String query, String expectedLabels) throws Exception {
        List<String> expected = expectedLabels.isBlank() ? List.of() : Arrays.asList(expectedLabels.split(","));

        JsonNode body = list(query + "&size=100");

        assertThat(ids(body)).containsExactlyInAnyOrderElementsOf(idsOf(expected));
        assertThat(body.at("/page/totalElements").asLong()).isEqualTo(expected.size());
        assertTotals(body.get("totals"), expected);
    }

    @Test
    void varsayilanSiralamaTarihAzalan() throws Exception {
        assertThat(ids(list("size=100"))).containsExactlyElementsOf(idsOf(List.of("t7", "t6", "t4", "t5", "t2", "t1", "t3")));
    }

    @Test
    void tutaraGoreArtanSiralama() throws Exception {
        assertThat(ids(list("sort=amount,asc&size=100")))
                .containsExactlyElementsOf(idsOf(List.of("t2", "t1", "t7", "t6", "t3", "t4", "t5")));
    }

    @Test
    void ayniTarihteIdAzalanIleKararliSira() throws Exception {
        insert("t8", USER_A, GROCERY, "EXPENSE", "10.00", "2026-12-07", "aynı gün", "CASH", "MANUAL", null, false);

        assertThat(ids(list("size=2"))).containsExactlyElementsOf(idsOf(List.of("t8", "t7")));
    }

    @Test
    void sayfalamaToplamlariSayfadanBagimsiz() throws Exception {
        JsonNode lastPage = list("size=3&page=2");

        assertThat(ids(lastPage)).containsExactlyElementsOf(idsOf(List.of("t3")));
        assertThat(lastPage.at("/page/totalElements").asLong()).isEqualTo(7);
        assertThat(lastPage.at("/page/totalPages").asInt()).isEqualTo(3);
        assertThat(lastPage.at("/page/last").asBoolean()).isTrue();
        assertTotals(lastPage.get("totals"), List.of("t1", "t2", "t3", "t4", "t5", "t6", "t7"));
    }

    @Test
    void sayfaBoyutu100IleSinirli() throws Exception {
        assertThat(list("size=500").at("/page/size").asInt()).isEqualTo(100);
    }

    // ---------- yardımcılar ----------

    private JsonNode list(String query) throws Exception {
        String body = mvc.perform(get("/api/transactions?" + query).header("Authorization", bearer(USER_A)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json(body);
    }

    private static List<Long> ids(JsonNode body) {
        List<Long> ids = new ArrayList<>();
        body.at("/page/content").forEach(item -> ids.add(item.get("id").asLong()));
        return ids;
    }

    private List<Long> idsOf(List<String> labels) {
        return labels.stream().map(label -> rows.get(label).id()).toList();
    }

    private void assertTotals(JsonNode totals, List<String> labels) {
        BigDecimal income = sum(labels, "INCOME");
        BigDecimal expense = sum(labels, "EXPENSE");
        assertThat(totals.get("income").decimalValue()).isEqualByComparingTo(income);
        assertThat(totals.get("expense").decimalValue()).isEqualByComparingTo(expense);
        assertThat(totals.get("net").decimalValue()).isEqualByComparingTo(income.subtract(expense));
        assertThat(totals.get("count").asLong()).isEqualTo(labels.size());
    }

    private BigDecimal sum(List<String> labels, String type) {
        return labels.stream().map(rows::get).filter(r -> r.type().equals(type))
                .map(Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private void insert(String label, long userId, long categoryId, String type, String amount, String date,
                        String description, String paymentMethod, String source, Long sourceRefId, boolean deleted) {
        Timestamp now = Timestamp.from(Instant.now());
        GeneratedKeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var ps = connection.prepareStatement("""
                    INSERT INTO transactions (user_id, category_id, type, amount, transaction_date, description,
                        payment_method, source, source_ref_id, deleted_at, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", new String[] {"id"});
            ps.setLong(1, userId);
            ps.setLong(2, categoryId);
            ps.setString(3, type);
            ps.setBigDecimal(4, new BigDecimal(amount));
            ps.setObject(5, LocalDate.parse(date));
            ps.setString(6, description);
            ps.setString(7, paymentMethod);
            ps.setString(8, source);
            ps.setObject(9, sourceRefId);
            ps.setTimestamp(10, deleted ? now : null);
            ps.setTimestamp(11, now);
            ps.setTimestamp(12, now);
            return ps;
        }, keys);
        rows.put(label, new Row(keys.getKey().longValue(), type, new BigDecimal(amount)));
    }
}
