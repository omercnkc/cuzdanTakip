package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.entity.SplitType;
import com.cuzdan.group.exception.GroupErrorCode;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.service.GroupAccessService;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * GroupAccessService'in gerçek MySQL'e karşı sorguları (aktif üyelik, join fetch, grup/silinme filtresi) ve
 * hataların HTTP sözleşmesi. Grup uç noktaları 5.3'ten itibaren yazılacağı için HTTP tarafı yalnızca bu testte
 * yaşayan küçük bir prob controller'la denenir; gerçek uç noktalar aynı servisi aynı şekilde çağırır.
 * <p>
 * Senaryo: "Ev" grubunda 1 OWNER, 2 MEMBER, 3 ayrılmış (LEFT); 4 hiç üye değil. "İş" grubu yalnızca 4'ün.
 */
@Import(GroupAccessIntegrationTest.AccessProbeController.class)
class GroupAccessIntegrationTest extends AbstractIntegrationTest {

    private static final long OWNER = 1L;
    private static final long MEMBER = 2L;
    private static final long LEFT = 3L;
    private static final long OUTSIDER = 4L;
    private static final long MISSING_GROUP = 999_999L;

    @Autowired
    private GroupAccessService access;
    @Autowired
    private ExpenseGroupRepository groupRepository;
    @Autowired
    private GroupMemberRepository memberRepository;
    @Autowired
    private GroupExpenseRepository expenseRepository;

    private ExpenseGroup home;
    private long ownersExpense;
    private long membersExpense;
    private long otherGroupsExpense;

    @BeforeEach
    void seed() {
        home = groupRepository.save(new ExpenseGroup("Ev", null, OWNER, "ABCDEFGH"));
        addMember(home, OWNER, MemberRole.OWNER);
        addMember(home, MEMBER, MemberRole.MEMBER);
        addMember(home, LEFT, MemberRole.MEMBER);
        jdbc.update("UPDATE group_members SET status = 'LEFT' WHERE user_id = ?", LEFT);

        ExpenseGroup work = groupRepository.save(new ExpenseGroup("İş", null, OUTSIDER, "JKLMNPQR"));
        addMember(work, OUTSIDER, MemberRole.OWNER);

        ownersExpense = addExpense(home, OWNER);
        membersExpense = addExpense(home, MEMBER);
        otherGroupsExpense = addExpense(work, OUTSIDER);
    }

    // ---------- servis + gerçek sorgular ----------

    @Test
    void ayrilmisUyeArtikUyeSayilmaz() {
        assertError(() -> access.requireMember(home.getId(), LEFT), GroupErrorCode.GROUP_NOT_MEMBER);
    }

    @Test
    void donenUyelikteGrupYukluGelir() {
        // Test metodu işlem dışında: grup LAZY olsaydı getName() LazyInitializationException verirdi
        GroupMember member = access.requireMember(home.getId(), MEMBER);

        assertThat(member.getGroup().getName()).isEqualTo("Ev");
        assertThat(member.getRole()).isEqualTo(MemberRole.MEMBER);
    }

    @Test
    void baskaGrubunHarcamasiBuGrubunAdresiyle404() {
        // OWNER kendi grubunun adresiyle başka grubun harcamasını deneyemez
        assertError(() -> access.requireExpenseEditor(home.getId(), otherGroupsExpense, OWNER),
                GroupErrorCode.GROUP_EXPENSE_NOT_FOUND);
    }

    @Test
    void silinmisHarcamaDuzenlenemez404() {
        jdbc.update("UPDATE group_expenses SET deleted_at = NOW(6) WHERE id = ?", membersExpense);

        assertError(() -> access.requireExpenseEditor(home.getId(), membersExpense, MEMBER),
                GroupErrorCode.GROUP_EXPENSE_NOT_FOUND);
    }

    @Test
    void sahiplikDevrindenSonraYetkiHemenDegisir() {
        // Rol token'da değil DB'de: devir anında geçerli, yeniden giriş gerekmez
        jdbc.update("UPDATE group_members SET role = 'MEMBER' WHERE user_id = ? AND group_id = ?", OWNER, home.getId());
        jdbc.update("UPDATE group_members SET role = 'OWNER' WHERE user_id = ? AND group_id = ?", MEMBER, home.getId());

        assertError(() -> access.requireOwner(home.getId(), OWNER), GroupErrorCode.GROUP_OWNER_REQUIRED);
        assertThat(access.requireOwner(home.getId(), MEMBER).getUserId()).isEqualTo(MEMBER);
    }

    // ---------- HTTP sözleşmesi ----------

    @Test
    void tokensizIstek401() throws Exception {
        mvc.perform(get(probe(home.getId()))).andExpect(status().isUnauthorized());
    }

    @Test
    void uyeGrubuOkur() throws Exception {
        as(MEMBER, get(probe(home.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groupName").value("Ev"))
                .andExpect(jsonPath("$.role").value("MEMBER"));
    }

    @Test
    void uyeOlmayan403GrupYok404() throws Exception {
        expectError(as(OUTSIDER, get(probe(home.getId()))), HttpStatus.FORBIDDEN, GroupErrorCode.GROUP_NOT_MEMBER);
        expectError(as(OUTSIDER, get(probe(MISSING_GROUP))), HttpStatus.NOT_FOUND, GroupErrorCode.GROUP_NOT_FOUND);
    }

    @Test
    void ownerIslemiYalnizcaOwnerYapar() throws Exception {
        as(OWNER, put(probe(home.getId()))).andExpect(status().isNoContent());
        expectError(as(MEMBER, put(probe(home.getId()))), HttpStatus.FORBIDDEN, GroupErrorCode.GROUP_OWNER_REQUIRED);
    }

    @Test
    void harcamayiEkleyenVeOwnerDuzenler_digerUyeDuzenleyemez() throws Exception {
        as(MEMBER, put(probe(home.getId()) + "/expenses/" + membersExpense))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expenseId").value(membersExpense));
        as(OWNER, put(probe(home.getId()) + "/expenses/" + membersExpense)).andExpect(status().isOk());
        expectError(as(MEMBER, put(probe(home.getId()) + "/expenses/" + ownersExpense)),
                HttpStatus.FORBIDDEN, GroupErrorCode.GROUP_EXPENSE_EDIT_FORBIDDEN);
    }

    @Test
    void arsivlenmisGrupOkunurAmaDegistirilemez() throws Exception {
        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", home.getId());

        as(MEMBER, get(probe(home.getId()))).andExpect(status().isOk());
        expectError(as(OWNER, put(probe(home.getId()))), HttpStatus.CONFLICT, GroupErrorCode.GROUP_ARCHIVED);
        expectError(as(MEMBER, put(probe(home.getId()) + "/expenses/" + membersExpense)),
                HttpStatus.CONFLICT, GroupErrorCode.GROUP_ARCHIVED);
    }

    // ---------- yardımcılar ----------

    private void addMember(ExpenseGroup group, long userId, MemberRole role) {
        memberRepository.save(new GroupMember(group, userId, role, "Kullanıcı " + userId,
                "kullanici" + userId + "@example.com", Instant.now()));
    }

    private long addExpense(ExpenseGroup group, long createdBy) {
        return expenseRepository.save(new GroupExpense(group, createdBy, new BigDecimal("300.00"), "Market",
                ExpenseCategory.FOOD, LocalDate.of(2026, 12, 5), SplitType.EQUAL, createdBy)).getId();
    }

    private static String probe(long groupId) {
        return "/api/test-access/groups/" + groupId;
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(userId)));
    }

    private static void expectError(ResultActions result, HttpStatus status, GroupErrorCode code) throws Exception {
        result.andExpect(status().is(status.value()))
                .andExpect(jsonPath("$.code").value(code.code()))
                .andExpect(jsonPath("$.message").value(code.defaultMessage()));
    }

    private static void assertError(ThrowingCallable call, GroupErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BaseException.class)
                .extracting(e -> ((BaseException) e).getErrorCode())
                .isEqualTo(code);
    }

    /** Gerçek grup uç noktalarının kullanacağı kalıp: önce yetki, sonra iş. Yalnızca bu testin context'inde var. */
    @RestController
    @RequestMapping("/api/test-access/groups/{groupId}")
    static class AccessProbeController {

        private final GroupAccessService access;

        AccessProbeController(GroupAccessService access) {
            this.access = access;
        }

        @GetMapping
        Map<String, Object> read(@PathVariable Long groupId) {
            GroupMember member = access.requireMember(groupId, CurrentUser.currentId());
            return Map.of("groupName", member.getGroup().getName(), "role", member.getRole());
        }

        @PutMapping
        @ResponseStatus(HttpStatus.NO_CONTENT)
        void ownerAction(@PathVariable Long groupId) {
            access.requireOwner(groupId, CurrentUser.currentId());
        }

        @PutMapping("/expenses/{expenseId}")
        Map<String, Object> editExpense(@PathVariable Long groupId, @PathVariable Long expenseId) {
            GroupExpense expense = access.requireExpenseEditor(groupId, expenseId, CurrentUser.currentId());
            return Map.of("expenseId", expense.getId());
        }
    }
}
