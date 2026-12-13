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
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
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
    private final EntityManager entityManager;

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
        if (!member.isOwner()) {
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
        if (!creator && !member.isOwner()) {
            throw new ForbiddenException(GROUP_EXPENSE_EDIT_FORBIDDEN);
        }
        ensureActive(member.getGroup());
        return expense;
    }

    /**
     * Grubun satırını işlem sonuna kadar kilitler ({@code SELECT ... FOR UPDATE}) ve durumunu yeniden okur.
     * Bakiyeyi değiştiren yazmalar (harcama ekle/düzenle/sil) ile bakiyenin 0 olmasına dayanan işlemler
     * (arşivleme, ayrılma, üye çıkarma) aynı satırda sıraya girer. Kilit olmasaydı: arşivleme "bakiyeler 0"
     * gördükten hemen sonra, commit'inden önce, eşzamanlı bir harcama eklenebilir ve arşivli grupta borç kalırdı.
     * <p>
     * {@code refresh}: grup bu işlemde yetki sorgusuyla zaten okunmuştu; kilit beklerken başka işlem arşivleyip
     * commit etmiş olabilir. Önbellekteki eski "ACTIVE" yerine güncel durum okunur, sonra yeniden kontrol edilir.
     * MANDATORY: kilit ancak çağıranın işlemi içinde anlamlıdır (işlem yoksa hemen bırakılırdı).
     *
     * @throws ConflictException GROUP_ARCHIVED – kilit beklerken grup arşivlenmiş
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForWrite(ExpenseGroup group) {
        entityManager.refresh(group, LockModeType.PESSIMISTIC_WRITE);
        ensureActive(group);
    }

    /**
     * {@link #lockForWrite} gibi kilitler ama arşivli grubu reddetmez: hesap kapatma (6.5) arşivli gruplardaki
     * üyeliği de USER_PASSIVE yapar.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForUpdate(ExpenseGroup group) {
        entityManager.refresh(group, LockModeType.PESSIMISTIC_WRITE);
    }

    private static void ensureActive(ExpenseGroup group) {
        if (!group.isActive()) {
            throw new ConflictException(GROUP_ARCHIVED);
        }
    }
}
