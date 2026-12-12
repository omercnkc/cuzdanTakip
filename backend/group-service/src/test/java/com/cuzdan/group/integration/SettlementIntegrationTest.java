package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.event.GroupSettlementCreatedEvent;
import com.cuzdan.group.event.GroupSettlementRespondedEvent;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * Borç kapatma (5.10). A (1) sahip; B (2), C (3) üyeler; E (5) dışarıdan.
 * Başlangıç: A 300 ödedi, üçe eşit → A +200, B −100, C −100.
 */
@RecordApplicationEvents
class SettlementIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long E = 5L;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ApplicationEvents events;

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
        expense(A, "300.00", List.of(A, B, C));
    }

    @Test
    void borcluOdemeBildirir_bakiyeOnayaKadarDegismez() throws Exception {
        as(B, post(settlements()), pay(A, "60", "  Elden verdim  "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.fromName").value("Ad2 Soyad2"))
                .andExpect(jsonPath("$.toName").value("Ad1 Soyad1"))
                .andExpect(jsonPath("$.note").value("Elden verdim"))
                .andExpect(jsonPath("$.confirmedAt").value(nullValue()))
                .andExpect(jsonPath("$.canRespond").value(false));

        as(A, get(balances())).andExpect(jsonPath("$[*].balance", contains(200.0, -100.0, -100.0)));
        assertThat(events.stream(GroupSettlementCreatedEvent.class)).singleElement().satisfies(e -> {
            assertThat(e.fromUserId()).isEqualTo(B);
            assertThat(e.toUserId()).isEqualTo(A);
            assertThat(e.fromName()).isEqualTo("Ad2 Soyad2");
            assertThat(e.amount().toPlainString()).isEqualTo("60.00"); // istekte "60": ölçek 2'ye getirildi
        });
    }

    @Test
    void tutarKalanBorcuAsamaz_onayBekleyenlerDusulur() throws Exception {
        as(B, post(settlements()), pay(A, "60.00", null)).andExpect(status().isCreated());
        // Kalan: 100 − 60 = 40
        expectError(as(B, post(settlements()), pay(A, "40.01", null)), 422, "SETTLEMENT_EXCEEDS_DEBT")
                .andExpect(jsonPath("$.message").value("Ödenen tutar borçtan fazla olamaz (en fazla 40)"));
        as(B, post(settlements()), pay(A, "40.00", null)).andExpect(status().isCreated());
        expectError(as(B, post(settlements()), pay(A, "0.01", null)), 422, "SETTLEMENT_EXCEEDS_DEBT");
    }

    @Test
    void tutarAlicininKalanAlacaginiAsamaz() throws Exception {
        // C 120 öder, yalnızca B'ye: C −100 +120 = +20; B −100 −120 = −220
        expense(C, "120.00", List.of(B));
        expectError(as(B, post(settlements()), pay(C, "25.00", null)), 422, "SETTLEMENT_EXCEEDS_DEBT")
                .andExpect(jsonPath("$.message").value("Ödenen tutar borçtan fazla olamaz (en fazla 20)"));
        as(B, post(settlements()), pay(C, "20.00", null)).andExpect(status().isCreated());
        as(B, post(settlements()), pay(A, "200.00", null)).andExpect(status().isCreated()); // kalan borç A'ya
    }

    @Test
    void bildirimKurallari() throws Exception {
        expectError(as(A, post(settlements()), pay(B, "10.00", null)), 422, "SETTLEMENT_NOT_DEBTOR");
        expectError(as(B, post(settlements()), pay(C, "10.00", null)), 422, "SETTLEMENT_RECIPIENT_NOT_CREDITOR");
        expectError(as(B, post(settlements()), pay(B, "10.00", null)), 422, "SETTLEMENT_SELF");
        expectError(as(B, post(settlements()), pay(E, "10.00", null)), 422, "SETTLEMENT_RECIPIENT_NOT_MEMBER");
        expectError(as(B, post(settlements()), pay(A, "0", null)), 400, "VALIDATION_FAILED");
        expectError(as(B, post(settlements()), "{\"amount\":10}"), 400, "VALIDATION_FAILED");
        expectError(as(E, post(settlements()), pay(A, "10.00", null)), 403, "GROUP_NOT_MEMBER");
        assertThat(count("SELECT COUNT(*) FROM settlements")).isZero();
    }

    @Test
    void alacakliOnaylar_bakiyeVeOnbellekGuncellenir() throws Exception {
        as(A, get(balances())); // önbelleğe yazılır
        long id = settle(B, A, "60.00");

        as(A, post(settlement(id) + "/confirm"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedAt").value(notNullValue()))
                .andExpect(jsonPath("$.canRespond").value(false));

        assertThat(redis.hasKey("group:balances:" + groupId)).isFalse();
        as(B, get(balances())).andExpect(jsonPath("$[*].balance", contains(140.0, -40.0, -100.0)));
        assertThat(events.stream(GroupSettlementRespondedEvent.class)).singleElement().satisfies(e -> {
            assertThat(e.confirmed()).isTrue();
            assertThat(e.eventType()).isEqualTo("group.settlement.confirmed");
            assertThat(e.fromUserId()).isEqualTo(B);
        });
        expectError(as(A, post(settlement(id) + "/confirm")), 409, "SETTLEMENT_NOT_PENDING");
        expectError(as(A, post(settlement(id) + "/reject")), 409, "SETTLEMENT_NOT_PENDING");
    }

    @Test
    void yalnizcaAlacakliYanitlar_ownerDahil() throws Exception {
        expense(C, "120.00", List.of(B)); // C +20
        long toC = settle(B, C, "20.00");
        long toA = settle(B, A, "50.00");

        expectError(as(A, post(settlement(toC) + "/confirm")), 403, "SETTLEMENT_RESPOND_FORBIDDEN"); // OWNER bile
        expectError(as(B, post(settlement(toA) + "/confirm")), 403, "SETTLEMENT_RESPOND_FORBIDDEN"); // borçlu
        expectError(as(E, post(settlement(toA) + "/confirm")), 403, "GROUP_NOT_MEMBER");
        expectError(as(A, post(settlement(999_999) + "/confirm")), 404, "SETTLEMENT_NOT_FOUND");
        as(C, post(settlement(toC) + "/confirm")).andExpect(status().isOk());
    }

    @Test
    void reddedilenBakiyeyeGirmez_kapasiteyiGeriVerir() throws Exception {
        long id = settle(B, A, "100.00");
        expectError(as(B, post(settlements()), pay(A, "1.00", null)), 422, "SETTLEMENT_EXCEEDS_DEBT");

        as(A, post(settlement(id) + "/reject")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REJECTED"));

        as(A, get(balances())).andExpect(jsonPath("$[*].balance", contains(200.0, -100.0, -100.0)));
        assertThat(events.stream(GroupSettlementRespondedEvent.class)).singleElement()
                .satisfies(e -> assertThat(e.eventType()).isEqualTo("group.settlement.rejected"));
        as(B, post(settlements()), pay(A, "100.00", null)).andExpect(status().isCreated()); // yeniden bildirebilir
    }

    @Test
    void listeFiltreSayfalama() throws Exception {
        long first = settle(B, A, "10.00");
        long second = settle(C, A, "20.00");
        long third = settle(B, A, "30.00");
        as(A, post(settlement(first) + "/confirm")).andExpect(status().isOk());

        as(A, get(settlements()))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[*].id", contains((int) third, (int) second, (int) first)))
                .andExpect(jsonPath("$.content[*].canRespond", contains(true, true, false)));
        as(B, get(settlements() + "?status=PENDING"))
                .andExpect(jsonPath("$.content[*].id", contains((int) third, (int) second)))
                .andExpect(jsonPath("$.content[*].canRespond", contains(false, false)));
        as(C, get(settlements() + "?size=1&sort=amount,asc"))
                .andExpect(jsonPath("$.content[*].amount", contains(10.0)))
                .andExpect(jsonPath("$.totalPages").value(3));
        expectError(as(A, get(settlements() + "?sort=fromUserId")), 400, "INVALID_SORT_FIELD");
        expectError(as(E, get(settlements())), 403, "GROUP_NOT_MEMBER");
    }

    @Test
    void herkesOdeyinceSadelestirmeBos_grupArsivlenir() throws Exception {
        long fromB = settle(B, A, "100.00");
        long fromC = settle(C, A, "100.00");
        expectError(as(A, delete("/api/groups/" + groupId)), 422, "GROUP_PENDING_SETTLEMENTS");

        as(A, post(settlement(fromB) + "/confirm")).andExpect(status().isOk());
        as(A, post(settlement(fromC) + "/confirm")).andExpect(status().isOk());

        as(A, get(balances())).andExpect(jsonPath("$[*].balance", contains(0.0, 0.0, 0.0)));
        as(A, get(balances() + "/simplified")).andExpect(jsonPath("$.length()").value(0));
        as(A, delete("/api/groups/" + groupId)).andExpect(status().isNoContent());
    }

    // ---------- yardımcılar ----------

    private String settlements() {
        return "/api/groups/" + groupId + "/settlements";
    }

    private String settlement(long id) {
        return settlements() + "/" + id;
    }

    private String balances() {
        return "/api/groups/" + groupId + "/balances";
    }

    private long settle(long from, long to, String amount) throws Exception {
        String body = as(from, post(settlements()), pay(to, amount, null)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private static String pay(long to, String amount, String note) {
        return note == null ? "{\"toUserId\":%d,\"amount\":%s}".formatted(to, amount)
                : "{\"toUserId\":%d,\"amount\":%s,\"note\":\"%s\"}".formatted(to, amount, note);
    }

    private void expense(long paidBy, String amount, List<Long> participants) throws Exception {
        as(paidBy, post("/api/groups/" + groupId + "/expenses"), """
                {"description":"Harcama","amount":%s,"paidByUserId":%d,"expenseDate":"2026-12-05",
                 "splitType":"EQUAL","participantIds":%s}""".formatted(amount, paidBy, participants))
                .andExpect(status().isCreated());
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class);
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
