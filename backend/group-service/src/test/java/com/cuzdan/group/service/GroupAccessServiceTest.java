package com.cuzdan.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.GroupStatus;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.entity.SplitType;
import com.cuzdan.group.exception.GroupErrorCode;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Kontrol sırasının birim testi (veritabanısız). Sorguların kendisi GroupAccessIntegrationTest'te gerçek
 * MySQL'e karşı denenir.
 */
@ExtendWith(MockitoExtension.class)
class GroupAccessServiceTest {

    private static final long GROUP = 10L;
    private static final long OWNER = 1L;
    private static final long MEMBER = 2L;
    private static final long EXPENSE = 100L;

    @Mock
    private ExpenseGroupRepository groupRepository;
    @Mock
    private GroupMemberRepository memberRepository;
    @Mock
    private GroupExpenseRepository expenseRepository;
    @InjectMocks
    private GroupAccessService access;

    private ExpenseGroup group;

    @BeforeEach
    void setUp() {
        group = new ExpenseGroup("Ev", null, OWNER, "ABCDEFGH");
    }

    // ---------- requireMember ----------

    @Test
    void aktifUyeIcinUyelikDonerVeGrupVarligiAyricaSorgulanmaz() {
        GroupMember member = member(MEMBER, MemberRole.MEMBER);

        assertThat(access.requireMember(GROUP, MEMBER)).isSameAs(member);
        verifyNoInteractions(groupRepository);
    }

    @Test
    void uyeDegilseGrupVarsa403() {
        given(memberRepository.findActiveWithGroup(GROUP, 99L)).willReturn(Optional.empty());
        given(groupRepository.existsById(GROUP)).willReturn(true);

        assertError(() -> access.requireMember(GROUP, 99L), ForbiddenException.class, GroupErrorCode.GROUP_NOT_MEMBER);
    }

    @Test
    void grupYoksa404() {
        given(memberRepository.findActiveWithGroup(GROUP, MEMBER)).willReturn(Optional.empty());
        given(groupRepository.existsById(GROUP)).willReturn(false);

        assertError(() -> access.requireMember(GROUP, MEMBER), ResourceNotFoundException.class,
                GroupErrorCode.GROUP_NOT_FOUND);
    }

    @Test
    void arsivlenmisGrupOkunabilir() {
        archive();
        GroupMember member = member(MEMBER, MemberRole.MEMBER);

        assertThat(access.requireMember(GROUP, MEMBER)).isSameAs(member);
    }

    // ---------- requireActiveGroupMember ----------

    @Test
    void arsivlenmisGruptaUyeDegisiklikYapamaz409() {
        archive();
        member(MEMBER, MemberRole.MEMBER);

        assertError(() -> access.requireActiveGroupMember(GROUP, MEMBER), ConflictException.class,
                GroupErrorCode.GROUP_ARCHIVED);
    }

    // ---------- requireOwner ----------

    @Test
    void ownerGecer() {
        GroupMember owner = member(OWNER, MemberRole.OWNER);

        assertThat(access.requireOwner(GROUP, OWNER)).isSameAs(owner);
    }

    @Test
    void memberOwnerIslemiYapamaz403() {
        member(MEMBER, MemberRole.MEMBER);

        assertError(() -> access.requireOwner(GROUP, MEMBER), ForbiddenException.class,
                GroupErrorCode.GROUP_OWNER_REQUIRED);
    }

    @Test
    void arsivliGruptaMembereOnceRolHatasiSoylenir() {
        // Önce "kimsin", sonra "kaynağın durumu": yetkisi olmayana 409 değil 403
        archive();
        member(MEMBER, MemberRole.MEMBER);

        assertError(() -> access.requireOwner(GROUP, MEMBER), ForbiddenException.class,
                GroupErrorCode.GROUP_OWNER_REQUIRED);
    }

    @Test
    void arsivliGruptaOwnerDegisiklikYapamaz409() {
        archive();
        member(OWNER, MemberRole.OWNER);

        assertError(() -> access.requireOwner(GROUP, OWNER), ConflictException.class, GroupErrorCode.GROUP_ARCHIVED);
    }

    // ---------- requireExpenseEditor ----------

    @Test
    void harcamayiEkleyenDuzenleyebilir() {
        member(MEMBER, MemberRole.MEMBER);
        GroupExpense expense = expenseCreatedBy(MEMBER);

        assertThat(access.requireExpenseEditor(GROUP, EXPENSE, MEMBER)).isSameAs(expense);
    }

    @Test
    void ownerBaskasininHarcamasiniDuzenleyebilir() {
        member(OWNER, MemberRole.OWNER);
        GroupExpense expense = expenseCreatedBy(MEMBER);

        assertThat(access.requireExpenseEditor(GROUP, EXPENSE, OWNER)).isSameAs(expense);
    }

    @Test
    void memberBaskasininHarcamasiniDuzenleyemez403() {
        member(MEMBER, MemberRole.MEMBER);
        expenseCreatedBy(OWNER);

        assertError(() -> access.requireExpenseEditor(GROUP, EXPENSE, MEMBER), ForbiddenException.class,
                GroupErrorCode.GROUP_EXPENSE_EDIT_FORBIDDEN);
    }

    @Test
    void harcamaBuGruptaYoksa404() {
        member(OWNER, MemberRole.OWNER);
        given(expenseRepository.findByIdAndGroupIdAndDeletedAtIsNull(EXPENSE, GROUP)).willReturn(Optional.empty());

        assertError(() -> access.requireExpenseEditor(GROUP, EXPENSE, OWNER), ResourceNotFoundException.class,
                GroupErrorCode.GROUP_EXPENSE_NOT_FOUND);
    }

    @Test
    void uyeOlmayanHarcamaninVarliginiOgrenemez() {
        // Üyelik kontrolü harcama sorgusundan önce: dışarıdan biri harcama kimliklerini deneyemez
        given(memberRepository.findActiveWithGroup(GROUP, 99L)).willReturn(Optional.empty());
        given(groupRepository.existsById(GROUP)).willReturn(true);

        assertError(() -> access.requireExpenseEditor(GROUP, EXPENSE, 99L), ForbiddenException.class,
                GroupErrorCode.GROUP_NOT_MEMBER);
        verify(expenseRepository, never()).findByIdAndGroupIdAndDeletedAtIsNull(anyLong(), anyLong());
    }

    @Test
    void arsivliGruptaHarcamaDuzenlenemez409() {
        archive();
        member(MEMBER, MemberRole.MEMBER);
        expenseCreatedBy(MEMBER);

        assertError(() -> access.requireExpenseEditor(GROUP, EXPENSE, MEMBER), ConflictException.class,
                GroupErrorCode.GROUP_ARCHIVED);
    }

    // ---------- yardımcılar ----------

    private GroupMember member(long userId, MemberRole role) {
        GroupMember member = new GroupMember(group, userId, role, "Kullanıcı " + userId, userId + "@example.com",
                Instant.parse("2026-12-01T10:00:00Z"));
        given(memberRepository.findActiveWithGroup(GROUP, userId)).willReturn(Optional.of(member));
        return member;
    }

    private GroupExpense expenseCreatedBy(long userId) {
        GroupExpense expense = new GroupExpense(group, userId, new BigDecimal("300.00"), "Market",
                ExpenseCategory.FOOD, LocalDate.of(2026, 12, 5), SplitType.EQUAL, userId);
        given(expenseRepository.findByIdAndGroupIdAndDeletedAtIsNull(EXPENSE, GROUP)).willReturn(Optional.of(expense));
        return expense;
    }

    /** Arşivleme 5.3'te gelecek; entity'de henüz durum değiştiren metot yok. */
    private void archive() {
        ReflectionTestUtils.setField(group, "status", GroupStatus.ARCHIVED);
    }

    private static void assertError(ThrowingCallable call, Class<? extends BaseException> type, GroupErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(type)
                .extracting(e -> ((BaseException) e).getErrorCode())
                .isEqualTo(code);
    }
}
