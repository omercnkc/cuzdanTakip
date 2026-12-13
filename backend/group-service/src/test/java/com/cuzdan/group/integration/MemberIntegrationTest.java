package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.Settlement;
import com.cuzdan.group.entity.SplitType;
import com.cuzdan.group.event.GroupMemberLeftEvent;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.SettlementRepository;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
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

/** Üyeler (5.6). A (1) sahip; B (2) ve C (3) kodla katılan üyeler; D (4) dışarıdan biri. */
@RecordApplicationEvents
class MemberIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ExpenseGroupRepository groupRepository;
    @Autowired
    private GroupExpenseRepository expenseRepository;
    @Autowired
    private SettlementRepository settlementRepository;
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
    }

    // ---------- listeleme ----------

    @Test
    void uyelerBakiyeleriyleGelir_onceOwner() throws Exception {
        // B 90 ödedi, üç eşit pay: B +60, A −30, C −30
        addExpense(B, "90.00", Map.of(A, "30.00", B, "30.00", C, "30.00"));

        as(C, get(members()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].userId").value(A))
                .andExpect(jsonPath("$[0].role").value("OWNER"))
                .andExpect(jsonPath("$[0].displayName").value("Ad1 Soyad1"))
                .andExpect(jsonPath("$[0].balance").value(-30.0))
                .andExpect(jsonPath("$[1].userId").value(B))
                .andExpect(jsonPath("$[1].balance").value(60.0))
                .andExpect(jsonPath("$[2].userId").value(C))
                .andExpect(jsonPath("$[2].balance").value(-30.0));
        expectError(as(D, get(members())), 403, "GROUP_NOT_MEMBER");
    }

    @Test
    void devirdenSonraYeniOwnerBasta_arsivliGruptaListeOkunur() throws Exception {
        as(A, patch("/api/groups/" + groupId + "/owner"), "{\"newOwnerId\":" + C + "}").andExpect(status().isOk());
        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);

        as(B, get(members())).andExpect(jsonPath("$[0].userId").value(C)).andExpect(jsonPath("$[1].userId").value(A));
    }

    // ---------- çıkarma ----------

    @Test
    void ownerBakiyesiSifirOlanUyeyiCikarir() throws Exception {
        as(A, delete(members() + "/" + C)).andExpect(status().isNoContent());

        assertThat(memberStatus(C)).isEqualTo("LEFT");
        as(A, get(members())).andExpect(jsonPath("$.length()").value(2));
        expectError(as(C, get("/api/groups/" + groupId)), 403, "GROUP_NOT_MEMBER");
        assertThat(events.stream(GroupMemberLeftEvent.class)).singleElement().satisfies(e -> {
            assertThat(e.userId()).isEqualTo(C);
            assertThat(e.removedBy()).isEqualTo(A);
            assertThat(e.reason()).isEqualTo("REMOVED");
            assertThat(e.memberIds()).containsExactlyInAnyOrder(A, B); // çıkarılan hariç kalanlar
        });
        expectError(as(A, delete(members() + "/" + C)), 404, "GROUP_MEMBER_NOT_FOUND"); // zaten ayrıldı
    }

    @Test
    void cikarmaKurallari() throws Exception {
        expectError(as(B, delete(members() + "/" + C)), 403, "GROUP_OWNER_REQUIRED");
        expectError(as(A, delete(members() + "/" + A)), 422, "GROUP_CANNOT_REMOVE_SELF");
        expectError(as(A, delete(members() + "/" + D)), 404, "GROUP_MEMBER_NOT_FOUND");

        addExpense(A, "100.00", Map.of(A, "50.00", B, "50.00")); // B −50
        expectError(as(A, delete(members() + "/" + B)), 422, "GROUP_BALANCE_NOT_ZERO");
        assertThat(memberStatus(B)).isEqualTo("ACTIVE");
    }

    @Test
    void bakiyeSifirOlsaDaBekleyenOdemeVarkenCikarilamaz() throws Exception {
        addSettlement(C, A, "20.00"); // C → A, onay bekliyor (C'nin bakiyesi şu an 0)

        expectError(as(A, delete(members() + "/" + C)), 422, "GROUP_PENDING_SETTLEMENTS");
    }

    // ---------- ayrılma ----------

    @Test
    void uyeBakiyesiSifirsaAyrilir() throws Exception {
        // B 100 ödedi A ile bölüştü (B +50), A 50'yi ödedi ve B onayladı → ikisi de 0
        addExpense(B, "100.00", Map.of(A, "50.00", B, "50.00"));
        long settlement = addSettlement(A, B, "50.00");
        jdbc.update("UPDATE settlements SET status = 'CONFIRMED', confirmed_at = NOW(6) WHERE id = ?", settlement);

        as(B, post(leave())).andExpect(status().isNoContent());

        assertThat(memberStatus(B)).isEqualTo("LEFT");
        assertThat(events.stream(GroupMemberLeftEvent.class)).singleElement().satisfies(e -> {
            assertThat(e.reason()).isEqualTo("LEFT");
            assertThat(e.removedBy()).isNull();
            assertThat(e.memberIds()).containsExactlyInAnyOrder(A, C);
        });
        expectError(as(B, post(leave())), 403, "GROUP_NOT_MEMBER");
    }

    @Test
    void ayrilmaKurallari() throws Exception {
        expectError(as(A, post(leave())), 422, "GROUP_OWNER_MUST_TRANSFER");

        addExpense(A, "60.00", Map.of(A, "30.00", B, "30.00")); // B −30
        expectError(as(B, post(leave())), 422, "GROUP_BALANCE_NOT_ZERO");

        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);
        expectError(as(C, post(leave())), 409, "GROUP_ARCHIVED");
    }

    // ---------- yardımcılar ----------

    private String members() {
        return "/api/groups/" + groupId + "/members";
    }

    private String leave() {
        return "/api/groups/" + groupId + "/leave";
    }

    private void addExpense(long paidBy, String amount, Map<Long, String> shares) {
        ExpenseGroup group = groupRepository.findById(groupId).orElseThrow();
        GroupExpense expense = new GroupExpense(group, paidBy, new BigDecimal(amount), "Market",
                ExpenseCategory.FOOD, LocalDate.of(2026, 12, 5), SplitType.EXACT, paidBy);
        shares.forEach((userId, share) -> expense.addShare(userId, new BigDecimal(share), null));
        expenseRepository.save(expense);
        // Servisi atlayarak yazıldı: önbelleği servis yerine test siler (join sırasında 0 bakiye önbelleğe yazıldı)
        redis.delete("group:balances:" + groupId);
    }

    private long addSettlement(long from, long to, String amount) {
        ExpenseGroup group = groupRepository.findById(groupId).orElseThrow();
        return settlementRepository.save(new Settlement(group, from, to, new BigDecimal(amount), null)).getId();
    }

    private String memberStatus(long userId) {
        return jdbc.queryForObject("SELECT status FROM group_members WHERE group_id = ? AND user_id = ?",
                String.class, groupId, userId);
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
