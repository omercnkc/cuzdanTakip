package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.event.ExpenseShareItem;
import com.cuzdan.group.event.GroupExpenseCreatedEvent;
import com.cuzdan.group.event.GroupExpenseDeletedEvent;
import com.cuzdan.group.event.GroupExpenseUpdatedEvent;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** Grup harcamaları (5.8). A (1) sahip; B (2) ve C (3) kodla katılan üyeler; D (4) dışarıdan biri. */
@RecordApplicationEvents
class GroupExpenseIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ApplicationEvents events;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private long groupId;

    @BeforeEach
    void setUp() throws Exception {
        String body = as(A, post("/api/groups"), "{\"name\":\"Ev\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        groupId = objectMapper.readTree(body).get("id").asLong();
        String code = jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, groupId);
        for (long user : new long[] {B, C}) {
            as(user, post("/api/groups/join"), "{\"inviteCode\":\"" + code + "\"}").andExpect(status().isOk());
        }
    }

    @Nested
    class Ekleme {

        @Test
        void esitBolusturme_artanKurusOdeyene_olayPaylariTasir() throws Exception {
            as(B, post(expenses()), equal("100.00", B, List.of(A, B, C)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.amount").value(100.0))
                    .andExpect(jsonPath("$.currency").value("TRY"))
                    .andExpect(jsonPath("$.category").value("FOOD"))
                    .andExpect(jsonPath("$.paidByName").value("Ad2 Soyad2"))
                    .andExpect(jsonPath("$.createdBy").value(B))
                    .andExpect(jsonPath("$.editable").value(true))
                    .andExpect(jsonPath("$.shares[*].userId", contains(1, 2, 3)))
                    .andExpect(jsonPath("$.shares[*].amount", contains(33.33, 33.34, 33.33)))
                    .andExpect(jsonPath("$.shares[0].percent").value(nullValue()));

            assertThat(events.stream(GroupExpenseCreatedEvent.class)).singleElement().satisfies(e -> {
                assertThat(e.actorId()).isEqualTo(B);
                assertThat(e.actorName()).isEqualTo("Ad2 Soyad2");
                assertThat(e.groupName()).isEqualTo("Ev");
                assertThat(e.shares()).extracting(ExpenseShareItem::amount)
                        .usingElementComparator(BigDecimal::compareTo)
                        .containsExactly(new BigDecimal("33.33"), new BigDecimal("33.34"), new BigDecimal("33.33"));
            });
            // Bakiyeler: B 100 ödedi, payı 33,34 → +66,66; A ve C −33,33
            as(A, get("/api/groups/" + groupId + "/members"))
                    .andExpect(jsonPath("$[*].balance", contains(-33.33, 66.66, -33.33)));
        }

        @Test
        void tutarlaBolusturme_planOrnegi() throws Exception {
            as(A, post(expenses()), exact("1200.00", A, Map.of(A, "500.00", B, "400.00", C, "300.00")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.splitType").value("EXACT"))
                    .andExpect(jsonPath("$.shares[*].amount", contains(500.0, 400.0, 300.0)));

            expectError(as(A, post(expenses()), exact("1200.00", A, Map.of(A, "500.00", B, "400.00"))),
                    422, "SPLIT_SUM_MISMATCH")
                    .andExpect(jsonPath("$.message").value("Payların toplamı (900) harcama tutarına (1.200) eşit değil"));
        }

        @Test
        void yuzdeyleBolusturme_kalanKurusOdeyene() throws Exception {
            String json = """
                    {"description":"Taksi","amount":10.00,"paidByUserId":3,"category":"TRAVEL",
                     "expenseDate":"2026-12-06","splitType":"PERCENTAGE",
                     "shares":[{"userId":1,"percent":33.33},{"userId":2,"percent":33.33},{"userId":3,"percent":33.34}]}""";
            as(A, post(expenses()), json)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.shares[*].amount", contains(3.33, 3.33, 3.34)))
                    .andExpect(jsonPath("$.shares[*].percent", contains(33.33, 33.33, 33.34)));
        }

        @Test
        void dogrulamaKurallari() throws Exception {
            // Tip ile alanlar uyumsuz
            expectError(as(A, post(expenses()), """
                    {"description":"x","amount":10,"paidByUserId":1,"expenseDate":"2026-12-06","splitType":"EQUAL",
                     "shares":[{"userId":1,"amount":10}]}"""), 422, "SPLIT_FIELDS_MISMATCH")
                    .andExpect(jsonPath("$.message").value("EQUAL bölüştürmede yalnızca participantIds gönderilmeli"));
            expectError(as(A, post(expenses()), """
                    {"description":"x","amount":10,"paidByUserId":1,"expenseDate":"2026-12-06","splitType":"EXACT",
                     "shares":[{"userId":1,"percent":100}]}"""), 422, "SPLIT_FIELDS_MISMATCH");
            // Ödeyen ya da paylaşan grubun aktif üyesi değil
            expectError(as(A, post(expenses()), equal("30.00", D, List.of(A, B))), 422, "GROUP_EXPENSE_USER_NOT_MEMBER")
                    .andExpect(jsonPath("$.message").value("4 kimlikli kullanıcı grubun aktif üyesi değil"));
            expectError(as(A, post(expenses()), equal("30.00", A, List.of(A, D))), 422, "GROUP_EXPENSE_USER_NOT_MEMBER");
            expectError(as(A, post(expenses()), equal("30.00", A, List.of(A, A))), 422, "SPLIT_DUPLICATE_PARTICIPANT");
            // Bean Validation: tek alan kuralları
            expectError(as(A, post(expenses()), equal("0", A, List.of(A))), 400, "VALIDATION_FAILED");
            expectError(as(A, post(expenses()), equal("10.005", A, List.of(A))), 400, "VALIDATION_FAILED");
            expectError(as(A, post(expenses()), """
                    {"description":" ","amount":10,"paidByUserId":1,"expenseDate":"2026-12-06","splitType":"EQUAL",
                     "participantIds":[1]}"""), 400, "VALIDATION_FAILED");
            // Yetki ve grup durumu
            expectError(as(D, post(expenses()), equal("30.00", A, List.of(A))), 403, "GROUP_NOT_MEMBER");
            jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);
            expectError(as(A, post(expenses()), equal("30.00", A, List.of(A))), 409, "GROUP_ARCHIVED");

            assertThat(count("SELECT COUNT(*) FROM group_expenses")).isZero();
            assertThat(events.stream(GroupExpenseCreatedEvent.class)).isEmpty();
        }

        @Test
        void ayrilmisUyeyePayVerilemez() throws Exception {
            as(C, post("/api/groups/" + groupId + "/leave")).andExpect(status().isNoContent());

            expectError(as(A, post(expenses()), equal("30.00", A, List.of(A, C))), 422, "GROUP_EXPENSE_USER_NOT_MEMBER");
        }
    }

    @Nested
    class DuzenlemeVeSilme {

        @Test
        void ekleyenDuzenler_ayniKisininPayiYerindeGuncellenir() throws Exception {
            long id = create(B, equal("90.00", B, List.of(A, B, C)));
            Long shareIdOfA = shareId(id, A);

            // EQUAL 3 kişi → EXACT 2 kişi: A'nın satırı güncellenir, C'ninki silinir
            as(B, put(expense(id)), exact("100.00", A, Map.of(A, "70.00", B, "30.00")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.amount").value(100.0))
                    .andExpect(jsonPath("$.paidByUserId").value(A))
                    .andExpect(jsonPath("$.createdBy").value(B))
                    .andExpect(jsonPath("$.shares[*].userId", contains(1, 2)))
                    .andExpect(jsonPath("$.shares[*].amount", contains(70.0, 30.0)));

            assertThat(shareId(id, A)).isEqualTo(shareIdOfA);
            assertThat(count("SELECT COUNT(*) FROM expense_shares WHERE group_expense_id = " + id)).isEqualTo(2);
            assertThat(events.stream(GroupExpenseUpdatedEvent.class)).singleElement().satisfies(e -> {
                assertThat(e.version()).isEqualTo(1);
                assertThat(e.paidByUserId()).isEqualTo(A);
                assertThat(e.shares()).extracting(ExpenseShareItem::userId).containsExactlyInAnyOrder(A, B);
            });
        }

        @Test
        void duzenlemeYetkisi_ekleyenVeyaOwner() throws Exception {
            long byB = create(B, equal("30.00", B, List.of(B, C)));

            expectError(as(C, put(expense(byB)), equal("40.00", B, List.of(B, C))), 403, "GROUP_EXPENSE_EDIT_FORBIDDEN");
            as(A, put(expense(byB)), equal("40.00", B, List.of(B, C))).andExpect(status().isOk()); // OWNER
            expectError(as(C, delete(expense(byB))), 403, "GROUP_EXPENSE_EDIT_FORBIDDEN");
            expectError(as(A, put(expense(999_999)), equal("1", A, List.of(A))), 404, "GROUP_EXPENSE_NOT_FOUND");
        }

        @Test
        void silme_bakiyedenVeListedenDuser() throws Exception {
            long id = create(C, equal("60.00", C, List.of(A, C)));

            as(C, delete(expense(id))).andExpect(status().isNoContent());

            expectError(as(A, get(expense(id))), 404, "GROUP_EXPENSE_NOT_FOUND");
            expectError(as(C, delete(expense(id))), 404, "GROUP_EXPENSE_NOT_FOUND");
            as(A, get(expenses())).andExpect(jsonPath("$.totalElements").value(0));
            as(A, get("/api/groups/" + groupId + "/members")).andExpect(jsonPath("$[*].balance", contains(0.0, 0.0, 0.0)));
            assertThat(count("SELECT COUNT(*) FROM group_expenses WHERE deleted_at IS NOT NULL")).isEqualTo(1);
            assertThat(events.stream(GroupExpenseDeletedEvent.class)).singleElement().satisfies(e -> {
                assertThat(e.actorId()).isEqualTo(C);
                assertThat(e.participantIds()).containsExactlyInAnyOrder(A, C);
            });
        }

        @Test
        void arsivliGruptaOkunurAmaDuzenlenemez() throws Exception {
            long id = create(A, equal("30.00", A, List.of(A)));
            jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);

            as(A, get(expense(id))).andExpect(status().isOk()).andExpect(jsonPath("$.editable").value(false));
            expectError(as(A, delete(expense(id))), 409, "GROUP_ARCHIVED");
        }
    }

    @Nested
    class Liste {

        @BeforeEach
        void harcamalar() throws Exception {
            create(A, body("Market alışverişi", "120.00", A, "FOOD", "2026-12-01", List.of(A, B)));
            create(B, body("Elektrik faturası", "300.00", B, "BILLS", "2026-12-03", List.of(A, B, C)));
            create(C, body("%50 indirimli market", "45.50", C, "FOOD", "2026-12-05", List.of(B, C)));
            create(A, body("Kira", "9000.00", A, "RENT", "2026-11-28", List.of(A, B, C)));
        }

        @Test
        void varsayilanSiralamaEnYeniTarihOnce_satirAlanlari() throws Exception {
            as(B, get(expenses()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements").value(4))
                    .andExpect(jsonPath("$.size").value(20))
                    .andExpect(jsonPath("$.content[*].description",
                            contains("%50 indirimli market", "Elektrik faturası", "Market alışverişi", "Kira")))
                    .andExpect(jsonPath("$.content[0].participantCount").value(2))
                    .andExpect(jsonPath("$.content[0].myShare").value(22.75))
                    .andExpect(jsonPath("$.content[0].paidByName").value("Ad3 Soyad3"))
                    .andExpect(jsonPath("$.content[*].editable", contains(false, true, false, false)));
            // OWNER her harcamayı düzenleyebilir; payı olmayanın myShare'i null
            as(A, get(expenses())).andExpect(jsonPath("$.content[*].editable", contains(true, true, true, true)))
                    .andExpect(jsonPath("$.content[0].myShare").value(nullValue()));
        }

        @Test
        void filtreler() throws Exception {
            expectDescriptions("paidBy=1", "Market alışverişi", "Kira");
            expectDescriptions("participantId=3", "%50 indirimli market", "Elektrik faturası", "Kira");
            expectDescriptions("category=FOOD", "%50 indirimli market", "Market alışverişi");
            expectDescriptions("startDate=2026-12-01&endDate=2026-12-03", "Elektrik faturası", "Market alışverişi");
            expectDescriptions("minAmount=100&maxAmount=300", "Elektrik faturası", "Market alışverişi");
            // Büyük/küçük harf duyarsız (collation), % joker değil düz metin
            expectDescriptions("q=MARKET", "%50 indirimli market", "Market alışverişi");
            // URL şablonu % işaretini yeniden kodlardı; param() değeri olduğu gibi gönderir
            as(B, get(expenses()).param("q", "%")).andExpect(jsonPath("$.content[*].description",
                    contains("%50 indirimli market")));
            expectDescriptions("participantId=1&category=FOOD", "Market alışverişi");
        }

        @Test
        void sayfalamaVeSiralama() throws Exception {
            as(A, get(expenses() + "?size=3&page=1&sort=amount,asc"))
                    .andExpect(jsonPath("$.content[*].description", contains("Kira")))
                    .andExpect(jsonPath("$.page").value(1))
                    .andExpect(jsonPath("$.totalPages").value(2))
                    .andExpect(jsonPath("$.last").value(true));
            as(A, get(expenses() + "?size=500")).andExpect(jsonPath("$.size").value(100));

            expectError(as(A, get(expenses() + "?sort=createdBy")), 400, "INVALID_SORT_FIELD");
            expectError(as(A, get(expenses() + "?startDate=2026-12-05&endDate=2026-12-01")), 400,
                    "FILTER_INVALID_DATE_RANGE");
            expectError(as(A, get(expenses() + "?minAmount=500&maxAmount=100")), 400, "FILTER_INVALID_AMOUNT_RANGE");
            expectError(as(D, get(expenses())), 403, "GROUP_NOT_MEMBER");
        }

        private void expectDescriptions(String query, String... descriptions) throws Exception {
            as(B, get(expenses() + "?" + query)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].description", contains(descriptions)));
        }
    }

    /**
     * Yarış: arşivleme grubun satırını kilitleyip statüyü ARCHIVED yapar, commit'ten önce harcama isteği gelir.
     * İstek yetki kontrolünde (kilitsiz okuma) hâlâ ACTIVE görür, kilitte bekler; kilit bırakılınca grubu yeniden
     * okur ve 409 almalıdır. Kilit + refresh olmasaydı arşivlenmiş grupta harcama (yani borç) oluşurdu.
     */
    @Test
    void arsivlemeyleYarisanHarcamaKilitteBekler_veReddedilir() throws Exception {
        CountDownLatch archivedButNotCommitted = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> archiver = executor.submit(() -> new TransactionTemplate(transactionManager)
                    .executeWithoutResult(tx -> {
                        jdbc.queryForObject("SELECT id FROM expense_groups WHERE id = ? FOR UPDATE", Long.class, groupId);
                        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);
                        archivedButNotCommitted.countDown();
                        sleep(Duration.ofMillis(1500)); // istek bu sırada kilitte beklemeli
                    }));
            assertThat(archivedButNotCommitted.await(10, TimeUnit.SECONDS)).isTrue();

            long start = System.nanoTime();
            ResultActions result = as(B, post(expenses()), equal("30.00", B, List.of(A, B)));
            long waitedMs = (System.nanoTime() - start) / 1_000_000;

            archiver.get(10, TimeUnit.SECONDS);
            expectError(result, 409, "GROUP_ARCHIVED");
            assertThat(waitedMs).as("istek kilitte beklemeli").isGreaterThan(1000);
            assertThat(count("SELECT COUNT(*) FROM group_expenses")).isZero();
        } finally {
            executor.shutdownNow();
        }
    }

    // ---------- yardımcılar ----------

    private String expenses() {
        return "/api/groups/" + groupId + "/expenses";
    }

    private String expense(long id) {
        return expenses() + "/" + id;
    }

    private long create(long userId, String json) throws Exception {
        String body = as(userId, post(expenses()), json).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private static String equal(String amount, long paidBy, List<Long> participants) {
        return body("Market", amount, paidBy, "FOOD", "2026-12-05", participants);
    }

    private static String body(String description, String amount, long paidBy, String category, String date,
                               List<Long> participants) {
        return """
                {"description":"%s","amount":%s,"paidByUserId":%d,"category":"%s","expenseDate":"%s",
                 "splitType":"EQUAL","participantIds":%s}""".formatted(description, amount, paidBy, category, date,
                participants);
    }

    private static String exact(String amount, long paidBy, Map<Long, String> shares) {
        String items = String.join(",", shares.entrySet().stream()
                .map(e -> "{\"userId\":" + e.getKey() + ",\"amount\":" + e.getValue() + "}").toList());
        return """
                {"description":"Yemek","amount":%s,"paidByUserId":%d,"category":"FOOD","expenseDate":"2026-12-06",
                 "splitType":"EXACT","shares":[%s]}""".formatted(amount, paidBy, items);
    }

    private Long shareId(long expenseId, long userId) {
        return jdbc.queryForObject("SELECT id FROM expense_shares WHERE group_expense_id = ? AND user_id = ?",
                Long.class, expenseId, userId);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String json) throws Exception {
        return as(userId, request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static ResultActions expectError(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
