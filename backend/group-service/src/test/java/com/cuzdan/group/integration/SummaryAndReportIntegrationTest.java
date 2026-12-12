package com.cuzdan.group.integration;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.common.security.InternalApiKeyFilter;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * Özetler ve raporlar (5.11). A (1), B (2), C (3), D (4: hiçbir grupta değil).
 * <pre>
 * "Ev"    (A sahip; A, B, C): A 300 öder, üçe eşit → A +200, B −100, C −100
 * "Tatil" (A sahip; A, B)   : B 100 öder, ikiye eşit → B +50,  A −50
 * </pre>
 */
class SummaryAndReportIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;
    private static final YearMonth THIS_MONTH = YearMonth.now(ZoneId.of("Europe/Istanbul"));

    @Autowired
    private ObjectMapper objectMapper;

    private long home;
    private long trip;

    @BeforeEach
    void setUp() throws Exception {
        home = group(A, "Ev", B, C);
        trip = group(A, "Tatil", B);
        expense(home, A, "300.00", "FOOD", THIS_MONTH.atDay(1), List.of(A, B, C));
        expense(trip, B, "100.00", "TRAVEL", THIS_MONTH.atDay(1), List.of(A, B));
    }

    // ---------- /api/groups/me/summary ----------

    @Test
    void ozetim_toplamlarGruplarVeKisiDokumu() throws Exception {
        as(A, get("/api/groups/me/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOwed").value(50.0))
                .andExpect(jsonPath("$.totalReceivable").value(200.0))
                .andExpect(jsonPath("$.net").value(150.0))
                .andExpect(jsonPath("$.groupCount").value(2))
                .andExpect(jsonPath("$.groups[*].groupName", contains("Ev", "Tatil")))
                .andExpect(jsonPath("$.groups[*].balance", contains(200.0, -50.0)))
                // C bana 100 (Ev); B bana Ev'de 100 borçlu, ben Tatil'de B'ye 50 → net +50
                .andExpect(jsonPath("$.people[*].userId", contains(3, 2)))
                .andExpect(jsonPath("$.people[*].amount", contains(100.0, 50.0)))
                .andExpect(jsonPath("$.people[0].displayName").value("Ad3 Soyad3"))
                .andExpect(jsonPath("$.people[1].groups[*].groupName", contains("Ev", "Tatil")))
                .andExpect(jsonPath("$.people[1].groups[*].amount", contains(100.0, -50.0)));

        as(B, get("/api/groups/me/summary"))
                .andExpect(jsonPath("$.totalOwed").value(100.0))
                .andExpect(jsonPath("$.totalReceivable").value(50.0))
                .andExpect(jsonPath("$.net").value(-50.0))
                .andExpect(jsonPath("$.people[*].userId", contains(1)))
                .andExpect(jsonPath("$.people[0].amount").value(-50.0));
    }

    @Test
    void grubuOlmayan_sifirlar_arsivliGrupSayilmaz() throws Exception {
        as(D, get("/api/groups/me/summary"))
                .andExpect(jsonPath("$.totalOwed").value(0.0))
                .andExpect(jsonPath("$.groupCount").value(0))
                .andExpect(jsonPath("$.groups.length()").value(0))
                .andExpect(jsonPath("$.people.length()").value(0));

        long archived = group(D, "Eski");
        as(D, delete("/api/groups/" + archived)).andExpect(status().isNoContent());
        as(D, get("/api/groups/me/summary")).andExpect(jsonPath("$.groupCount").value(0));
    }

    // ---------- /internal ----------

    @Test
    void internalBakiyeOzeti_anahtarIster() throws Exception {
        mvc.perform(get("/internal/groups/users/" + A + "/balance-summary")
                        .header(InternalApiKeyFilter.HEADER, "test-internal-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalOwed").value(50.0))
                .andExpect(jsonPath("$.totalReceivable").value(200.0))
                .andExpect(jsonPath("$.groupCount").value(2));
        mvc.perform(get("/internal/groups/users/" + D + "/balance-summary")
                        .header(InternalApiKeyFilter.HEADER, "test-internal-key"))
                .andExpect(jsonPath("$.totalOwed").value(0.0))
                .andExpect(jsonPath("$.groupCount").value(0));

        expectError(mvc.perform(get("/internal/groups/users/" + A + "/balance-summary")), 401,
                "INTERNAL_API_KEY_INVALID");
        // Kullanıcı token'ı internal yolu açmaz
        expectError(as(A, get("/internal/groups/users/" + A + "/balance-summary")), 401, "INTERNAL_API_KEY_INVALID");
    }

    @Test
    void internalIstatistik_yalnizcaSayilar() throws Exception {
        long extra = group(D, "Arşivlenecek");
        as(D, delete("/api/groups/" + extra)).andExpect(status().isNoContent());
        long deleted = expense(home, A, "10.00", "OTHER", THIS_MONTH.atDay(2), List.of(A));
        as(A, delete("/api/groups/" + home + "/expenses/" + deleted)).andExpect(status().isNoContent());

        mvc.perform(get("/internal/stats").header(InternalApiKeyFilter.HEADER, "test-internal-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalGroups").value(3))
                .andExpect(jsonPath("$.activeGroups").value(2))
                .andExpect(jsonPath("$.totalGroupExpenses").value(2));
    }

    // ---------- grup raporları ----------

    @Test
    void kategoriDagilimi_tarihAraligi() throws Exception {
        expense(home, B, "900.00", "RENT", THIS_MONTH.minusMonths(1).atDay(10), List.of(A, B, C));
        expense(home, C, "60.00", "TRAVEL", THIS_MONTH.atDay(1), List.of(C));
        long deleted = expense(home, A, "5000.00", "SHOPPING", THIS_MONTH.atDay(1), List.of(A));
        as(A, delete("/api/groups/" + home + "/expenses/" + deleted)).andExpect(status().isNoContent()); // sayılmaz

        as(C, get(reports(home) + "/category-distribution"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keys", contains("RENT", "FOOD", "TRAVEL")))
                .andExpect(jsonPath("$.labels", contains("Kira", "Yemek", "Seyahat")))
                .andExpect(jsonPath("$.series", contains(900.0, 300.0, 60.0)))
                .andExpect(jsonPath("$.colors[0]").value("#6366f1"))
                .andExpect(jsonPath("$.total").value(1260.0));
        as(C, get(reports(home) + "/category-distribution?startDate=" + THIS_MONTH.atDay(1)))
                .andExpect(jsonPath("$.keys", contains("FOOD", "TRAVEL")))
                .andExpect(jsonPath("$.total").value(360.0));
        expectError(as(C, get(reports(home) + "/category-distribution?startDate=2026-12-05&endDate=2026-12-01")),
                400, "FILTER_INVALID_DATE_RANGE");
        expectError(as(C, get(reports(trip) + "/category-distribution")), 403, "GROUP_NOT_MEMBER");
    }

    @Test
    void uyeKatkisi_odedigiVePayi() throws Exception {
        expense(home, B, "900.00", "RENT", THIS_MONTH.minusMonths(1).atDay(10), List.of(A, B, C));
        expense(home, C, "60.00", "TRAVEL", THIS_MONTH.atDay(1), List.of(C));

        // Ödediği: A 300, B 900, C 60; Payı: A 100+300, B 100+300, C 100+300+60
        as(A, get(reports(home) + "/member-contribution"))
                .andExpect(jsonPath("$.categories", contains("Ad1 Soyad1", "Ad2 Soyad2", "Ad3 Soyad3")))
                .andExpect(jsonPath("$.series[0].name").value("Ödediği"))
                .andExpect(jsonPath("$.series[0].data", contains(300.0, 900.0, 60.0)))
                .andExpect(jsonPath("$.series[1].name").value("Payı"))
                .andExpect(jsonPath("$.series[1].data", contains(400.0, 400.0, 460.0)));
    }

    @Test
    void aylikTrend_bosAylar0() throws Exception {
        expense(home, B, "900.00", "RENT", THIS_MONTH.minusMonths(1).atDay(10), List.of(A, B, C));

        as(B, get(reports(home) + "/monthly-trend?months=3"))
                .andExpect(jsonPath("$.categories", contains(THIS_MONTH.minusMonths(2).toString(),
                        THIS_MONTH.minusMonths(1).toString(), THIS_MONTH.toString())))
                .andExpect(jsonPath("$.series[0].name").value("Harcama"))
                .andExpect(jsonPath("$.series[0].data", contains(0.0, 900.0, 300.0)));
        as(B, get(reports(home) + "/monthly-trend")).andExpect(jsonPath("$.categories.length()").value(12));
        expectError(as(B, get(reports(home) + "/monthly-trend?months=25")), 400, "VALIDATION_FAILED");
    }

    // ---------- yardımcılar ----------

    private String reports(long groupId) {
        return "/api/groups/" + groupId + "/reports";
    }

    private long group(long owner, String name, long... members) throws Exception {
        String body = as(owner, post("/api/groups"), "{\"name\":\"" + name + "\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();
        String code = jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, id);
        for (long member : members) {
            as(member, post("/api/groups/join"), "{\"inviteCode\":\"" + code + "\"}").andExpect(status().isOk());
        }
        return id;
    }

    private long expense(long groupId, long paidBy, String amount, String category, LocalDate date,
                         List<Long> participants) throws Exception {
        String body = as(paidBy, post("/api/groups/" + groupId + "/expenses"), """
                {"description":"Harcama","amount":%s,"paidByUserId":%d,"category":"%s","expenseDate":"%s",
                 "splitType":"EQUAL","participantIds":%s}""".formatted(amount, paidBy, category, date, participants))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String json) throws Exception {
        return as(userId, request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
