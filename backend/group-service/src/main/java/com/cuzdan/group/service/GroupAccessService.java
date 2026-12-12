package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.GROUP_ARCHIVED;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_EXPENSE_EDIT_FORBIDDEN;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_EXPENSE_NOT_FOUND;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_NOT_FOUND;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_NOT_MEMBER;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_OWNER_REQUIRED;

import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.GroupStatus;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grup yetkisinin tek yeri (plan §6.2). Grup rolleri JWT'de taşınmaz: grup başına değişir ve devredilebilir,
 * token ise 15 dakika boyunca eski bilgiyi taşırdı. Bu yüzden her istekte {@code group_members}'tan okunur.
 * <p>
 * Kontrol sırası her metotta aynıdır: grup var mı (404) → kullanıcı aktif üye mi (403) → rolü yetiyor mu (403)
 * → grup değişikliğe açık mı (409). Önce "kimsin", sonra "kaynağın durumu": üye olmayana grubun arşivli olduğu
 * bile söylenmez.
 * <p>
 * Dönen {@link GroupMember}'ın grubu yüklenmiş gelir (join fetch); çağıran servis grubu tekrar sorgulamaz.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupAccessService {

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupExpenseRepository expenseRepository;

    /**
     * Okuma yetkisi: kullanıcı grubun aktif üyesi. Arşivlenmiş grup da okunabilir (geçmiş harcamalar, bakiyeler).
     *
     * @throws ResourceNotFoundException GROUP_NOT_FOUND – grup yok
     * @throws ForbiddenException        GROUP_NOT_MEMBER – grup var, kullanıcı aktif üyesi değil
     */
    public GroupMember requireMember(Long groupId, Long userId) {
        return memberRepository.findActiveWithGroup(groupId, userId)
                .orElseThrow(() -> groupRepository.existsById(groupId)
                        ? new ForbiddenException(GROUP_NOT_MEMBER)
                        : new ResourceNotFoundException(GROUP_NOT_FOUND));
    }

    /**
     * Yazma yetkisi (üye düzeyi): harcama eklemek, ödeme bildirmek, gruptan ayrılmak gibi her üyenin yapabildiği
     * değişiklikler. {@link #requireMember} + grup ACTIVE olmalı.
     *
     * @throws ConflictException GROUP_ARCHIVED – grup arşivlenmiş
     */
    public GroupMember requireActiveGroupMember(Long groupId, Long userId) {
        GroupMember member = requireMember(groupId, userId);
        ensureActive(member.getGroup());
        return member;
    }

    /**
     * Sahip yetkisi: grubu düzenleme/arşivleme, üye çıkarma, sahiplik devri, davet ve davet kodu işlemleri.
     * Sahip işlemlerinin hepsi değişiklik olduğu için arşivlenmiş grupta reddedilir.
     *
     * @throws ForbiddenException GROUP_OWNER_REQUIRED – üye ama OWNER değil
     * @throws ConflictException  GROUP_ARCHIVED – grup arşivlenmiş
     */
    public GroupMember requireOwner(Long groupId, Long userId) {
        GroupMember member = requireMember(groupId, userId);
        if (member.getRole() != MemberRole.OWNER) {
            throw new ForbiddenException(GROUP_OWNER_REQUIRED);
        }
        ensureActive(member.getGroup());
        return member;
    }

    /**
     * Harcama düzenleme/silme yetkisi: harcamayı ekleyen kişi ya da grubun OWNER'ı. Harcama URL'deki gruba ait
     * değilse veya silinmişse "yok" sayılır; böylece başka grubun harcama kimliği bu grubun adresiyle denenemez.
     *
     * @return yetki kontrolünden geçmiş harcama (çağıran servis tekrar sorgulamaz)
     * @throws ResourceNotFoundException GROUP_EXPENSE_NOT_FOUND – harcama bu grupta yok ya da silinmiş
     * @throws ForbiddenException        GROUP_EXPENSE_EDIT_FORBIDDEN – ne ekleyen ne OWNER
     * @throws ConflictException         GROUP_ARCHIVED – grup arşivlenmiş
     */
    public GroupExpense requireExpenseEditor(Long groupId, Long expenseId, Long userId) {
        GroupMember member = requireMember(groupId, userId);
        GroupExpense expense = expenseRepository.findByIdAndGroupIdAndDeletedAtIsNull(expenseId, groupId)
                .orElseThrow(() -> new ResourceNotFoundException(GROUP_EXPENSE_NOT_FOUND));
        boolean creator = expense.getCreatedBy().equals(userId);
        if (!creator && member.getRole() != MemberRole.OWNER) {
            throw new ForbiddenException(GROUP_EXPENSE_EDIT_FORBIDDEN);
        }
        ensureActive(member.getGroup());
        return expense;
    }

    private static void ensureActive(ExpenseGroup group) {
        if (group.getStatus() != GroupStatus.ACTIVE) {
            throw new ConflictException(GROUP_ARCHIVED);
        }
    }
}
