package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.GroupInvitation;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.entity.Settlement;
import com.cuzdan.group.entity.SplitType;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupInvitationRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.repository.SettlementRepository;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * Grup uç noktaları (5.3) gerçek güvenlik zinciri ve MySQL ile. A (1) grubu kurar, B (2) üye olarak eklenir
 * (davetle katılma 5.5'te; burada satır doğrudan yazılır), C (3) dışarıdan biri.
 */
class GroupIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final String CODE_PATTERN = "^[A-HJ-NP-Z2-9]{8}$";

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ExpenseGroupRepository groupRepository;
    @Autowired
    private GroupMemberRepository memberRepository;
    @Autowired
    private GroupExpenseRepository expenseRepository;
    @Autowired
    private SettlementRepository settlementRepository;
    @Autowired
    private GroupInvitationRepository invitationRepository;

    // ---------- oluşturma ----------

    @Test
    void olusturanOwnerOlurVeDavetKoduUretilir() throws Exception {
        as(A, post("/api/groups"), "{\"name\":\"  Ev arkadaşları \",\"description\":\"   \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Ev arkadaşları"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.currency").value("TRY"))
                .andExpect(jsonPath("$.ownerId").value(A))
                .andExpect(jsonPath("$.myRole").value("OWNER"))
                .andExpect(jsonPath("$.memberCount").value(1))
                .andExpect(jsonPath("$.myBalance").value(0.0))
                .andExpect(jsonPath("$.inviteCode").value(matchesPattern(CODE_PATTERN)));

        Map<String, Object> owner = jdbc.queryForMap("SELECT role, status, display_name, email FROM group_members");
        assertThat(owner).containsEntry("role", "OWNER").containsEntry("status", "ACTIVE")
                .containsEntry("display_name", "kullanici1").containsEntry("email", "kullanici1@example.com");
    }

    @Test
    void bosAdReddedilir() throws Exception {
        as(A, post("/api/groups"), "{\"name\":\"  \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.validationErrors[0].field").value("name"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM expense_groups", Integer.class)).isZero();
    }

    // ---------- gruplarım ve bakiye ----------

    @Test
    void gruplarimBenimBakiyemleGelirArsivliSondadir() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);
        // A 300 ödedi, yarı yarıya: A +150, B −150
        addExpense(home, A, "300.00", Map.of(A, "150.00", B, "150.00"));
        // Silinmiş harcama ve onaylanmamış ödeme bakiyeye girmez
        long deleted = addExpense(home, B, "999.00", Map.of(A, "999.00"));
        jdbc.update("UPDATE group_expenses SET deleted_at = NOW(6) WHERE id = ?", deleted);
        addSettlement(home, B, A, "30.00", false);
        // B, A'ya 50 ödedi ve A onayladı: A +100, B −100
        addSettlement(home, B, A, "50.00", true);

        long old = createGroup(B, "Eski tatil");
        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", old);
        long trip = createGroup(B, "Kamp");

        as(A, get("/api/groups"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].myBalance").value(100.0))
                .andExpect(jsonPath("$[0].memberCount").value(2));

        as(B, get("/api/groups"))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].id").value(trip))
                .andExpect(jsonPath("$[1].id").value(home))
                .andExpect(jsonPath("$[1].myRole").value("MEMBER"))
                .andExpect(jsonPath("$[1].myBalance").value(-100.0))
                .andExpect(jsonPath("$[1].inviteCode").doesNotExist())
                .andExpect(jsonPath("$[2].id").value(old))
                .andExpect(jsonPath("$[2].status").value("ARCHIVED"));

        as(C, get("/api/groups")).andExpect(jsonPath("$.length()").value(0));
    }

    // ---------- detay ----------

    @Test
    void davetKoduYalnizcaOwneraDoner() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);

        as(A, get("/api/groups/" + home)).andExpect(jsonPath("$.inviteCode").value(matchesPattern(CODE_PATTERN)));
        as(B, get("/api/groups/" + home))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.inviteCode").doesNotExist());
        as(C, get("/api/groups/" + home)).andExpect(status().isForbidden());
    }

    // ---------- düzenleme ----------

    @Test
    void yalnizcaOwnerDuzenler() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);

        as(B, put("/api/groups/" + home), "{\"name\":\"B'nin adı\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("GROUP_OWNER_REQUIRED"));
        as(A, put("/api/groups/" + home), "{\"name\":\"Ev 2026\",\"description\":\"Kira ve faturalar\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Ev 2026"))
                .andExpect(jsonPath("$.memberCount").value(2));

        assertThat(jdbc.queryForMap("SELECT name, description, version FROM expense_groups WHERE id = ?", home))
                .containsEntry("name", "Ev 2026").containsEntry("description", "Kira ve faturalar")
                .containsEntry("version", 1L);
    }

    // ---------- arşivleme ----------

    @Test
    void bakiyeSifirDegilseArsivlenemez() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);
        addExpense(home, A, "100.00", Map.of(A, "50.00", B, "50.00"));

        expectError(as(A, delete("/api/groups/" + home)), 422, "GROUP_BALANCE_NOT_ZERO");
        assertThat(groupStatus(home)).isEqualTo("ACTIVE");
    }

    @Test
    void onayBekleyenOdemeVarkenArsivlenemez() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);
        addSettlement(home, B, A, "10.00", false);

        expectError(as(A, delete("/api/groups/" + home)), 422, "GROUP_PENDING_SETTLEMENTS");
    }

    @Test
    void borclarKapaninca_arsivlenir_davetlerIptalOlur_grupSaltOkunurKalir() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);
        addExpense(home, A, "100.00", Map.of(A, "50.00", B, "50.00"));
        addSettlement(home, B, A, "50.00", true);
        long invitation = addInvitation(home, "yeni@example.com");

        expectError(as(B, delete("/api/groups/" + home)), 403, "GROUP_OWNER_REQUIRED");
        as(A, delete("/api/groups/" + home)).andExpect(status().isNoContent());

        assertThat(groupStatus(home)).isEqualTo("ARCHIVED");
        assertThat(jdbc.queryForMap("SELECT status, responded_at IS NOT NULL AS responded FROM group_invitations "
                + "WHERE id = ?", invitation)).containsEntry("status", "CANCELLED").containsEntry("responded", 1L);

        as(B, get("/api/groups/" + home)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ARCHIVED"));
        expectError(as(A, put("/api/groups/" + home), "{\"name\":\"X\"}"), 409, "GROUP_ARCHIVED");
        expectError(as(A, delete("/api/groups/" + home)), 409, "GROUP_ARCHIVED");
    }

    // ---------- sahiplik devri ----------

    @Test
    void sahiplikDevredilir_eskiSahipMemberOlur() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);

        as(A, patch("/api/groups/" + home + "/owner"), "{\"newOwnerId\":" + B + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(B))
                .andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.inviteCode").doesNotExist());

        assertThat(role(home, A)).isEqualTo("MEMBER");
        assertThat(role(home, B)).isEqualTo("OWNER");
        assertThat(jdbc.queryForObject("SELECT owner_id FROM expense_groups WHERE id = ?", Long.class, home))
                .isEqualTo(B);

        // Yetki hemen değişir (token yenilemeye gerek yok)
        expectError(as(A, put("/api/groups/" + home), "{\"name\":\"X\"}"), 403, "GROUP_OWNER_REQUIRED");
        as(B, get("/api/groups/" + home)).andExpect(jsonPath("$.inviteCode").value(matchesPattern(CODE_PATTERN)));
    }

    @Test
    void sahiplikYalnizcaAktifBaskaUyeyeDevredilir() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);
        jdbc.update("UPDATE group_members SET status = 'LEFT' WHERE user_id = ?", B);
        String url = "/api/groups/" + home + "/owner";

        expectError(as(A, patch(url), "{\"newOwnerId\":" + A + "}"), 422, "GROUP_ALREADY_OWNER");
        expectError(as(A, patch(url), "{\"newOwnerId\":" + B + "}"), 422, "GROUP_NEW_OWNER_NOT_MEMBER");
        expectError(as(A, patch(url), "{\"newOwnerId\":" + C + "}"), 422, "GROUP_NEW_OWNER_NOT_MEMBER");
        as(A, patch(url), "{}").andExpect(status().isBadRequest());
        assertThat(role(home, A)).isEqualTo("OWNER");
    }

    // ---------- davet kodu ----------

    @Test
    void davetKoduYenileninceEskisiGecersizOlur() throws Exception {
        long home = createGroup(A, "Ev");
        addMember(home, B);
        String oldCode = inviteCode(home);

        expectError(as(B, post("/api/groups/" + home + "/invite-code/regenerate")), 403, "GROUP_OWNER_REQUIRED");
        as(A, post("/api/groups/" + home + "/invite-code/regenerate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inviteCode").value(matchesPattern(CODE_PATTERN)))
                .andExpect(jsonPath("$.inviteCode").value(not(oldCode)));

        assertThat(groupRepository.findByInviteCode(oldCode)).isEmpty();
        assertThat(groupRepository.findByInviteCode(inviteCode(home))).isPresent();
    }

    // ---------- yardımcılar ----------

    private long createGroup(long userId, String name) throws Exception {
        String body = as(userId, post("/api/groups"), "{\"name\":\"" + name + "\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private void addMember(long groupId, long userId) {
        ExpenseGroup group = groupRepository.findById(groupId).orElseThrow();
        memberRepository.save(new GroupMember(group, userId, MemberRole.MEMBER, "Kullanıcı " + userId,
                "kullanici" + userId + "@example.com", Instant.now()));
    }

    private long addExpense(long groupId, long paidBy, String amount, Map<Long, String> shares) {
        ExpenseGroup group = groupRepository.findById(groupId).orElseThrow();
        GroupExpense expense = new GroupExpense(group, paidBy, new BigDecimal(amount), "Market",
                ExpenseCategory.FOOD, LocalDate.of(2026, 12, 5), SplitType.EXACT, paidBy);
        shares.forEach((userId, share) -> expense.addShare(userId, new BigDecimal(share), null));
        return expenseRepository.save(expense).getId();
    }

    private void addSettlement(long groupId, long from, long to, String amount, boolean confirmed) {
        ExpenseGroup group = groupRepository.findById(groupId).orElseThrow();
        long id = settlementRepository.save(new Settlement(group, from, to, new BigDecimal(amount), null)).getId();
        if (confirmed) {
            jdbc.update("UPDATE settlements SET status = 'CONFIRMED', confirmed_at = NOW(6) WHERE id = ?", id);
        }
    }

    private long addInvitation(long groupId, String email) {
        ExpenseGroup group = groupRepository.findById(groupId).orElseThrow();
        return invitationRepository.save(new GroupInvitation(group, A, email, null,
                Instant.now().plus(Duration.ofDays(7)))).getId();
    }

    private String groupStatus(long groupId) {
        return jdbc.queryForObject("SELECT status FROM expense_groups WHERE id = ?", String.class, groupId);
    }

    private String role(long groupId, long userId) {
        return jdbc.queryForObject("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?",
                String.class, groupId, userId);
    }

    private String inviteCode(long groupId) {
        return jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, groupId);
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
