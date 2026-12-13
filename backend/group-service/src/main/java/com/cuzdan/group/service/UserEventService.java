package com.cuzdan.group.service;

import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberStatus;
import com.cuzdan.group.repository.GroupInvitationRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * auth-service'in kullanıcı olaylarını group-service verisine uygular (6.5, plan §5.2 A2–A3, §13.3).
 * Çağıran işlemin (idempotent tüketici) içinde çalışır.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserEventService {

    private final GroupMemberRepository memberRepository;
    private final GroupInvitationRepository invitationRepository;
    private final GroupAccessService access;
    private final AuthUserService authUsers;
    private final Clock clock;

    /**
     * user.updated: tüm üyelik satırlarındaki ad/e-posta kopyası tazelenir (ayrılmış üyelikler dahil: geçmiş
     * harcamalarda da yeni ad görünür) ve kullanıcı özeti önbelleği commit sonrası silinir.
     *
     * @return güncellenen üyelik sayısı
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int userUpdated(Long userId, String email, String firstName, String lastName) {
        String displayName = ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).strip();
        List<GroupMember> memberships = memberRepository.findByUserId(userId);
        memberships.forEach(member -> member.updateContact(displayName, email));
        afterCommit(() -> authUsers.evict(userId));
        log.info("Kullanıcı bilgisi üyeliklere yansıtıldı: userId={} üyelik={}", userId, memberships.size());
        return memberships.size();
    }

    /**
     * user.deactivated: kullanıcının her aktif üyeliği USER_PASSIVE olur. OWNER olduğu grupta sahiplik en eski
     * katılan aktif üyeye devredilir; başka aktif üye yoksa grup arşivlenir (bekleyen davetleri iptal edilir).
     * Kullanıcıya gönderilmiş bekleyen davetler de iptal edilir. Bakiye kontrolü gerekmez: auth-service hesabı
     * yalnızca tüm grup bakiyeleri 0 iken kapatır (5.13).
     *
     * @return pasifleştirilen üyelik sayısı
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int userDeactivated(Long userId) {
        Instant now = clock.instant();
        List<GroupMember> memberships = memberRepository.findActiveByUserIdWithGroup(userId);
        for (GroupMember member : memberships) {
            ExpenseGroup group = member.getGroup();
            // Grup id sırasıyla kilit: eşzamanlı harcama/arşiv ile çakışmaz, iki tüketici birbirini kilitlemez
            access.lockForUpdate(group);
            boolean wasOwner = member.isOwner();
            member.deactivateUser();
            // "Grupta tek aktif OWNER" UNIQUE'i satır satır denetlenir: önce eski sahip düşürülüp yazılmalı
            memberRepository.flush();
            if (wasOwner) {
                handOver(group, userId, now);
            }
        }
        int cancelled = invitationRepository.cancelPendingForInvitee(userId, now);
        afterCommit(() -> authUsers.evict(userId));
        log.info("Hesabı kapatılan kullanıcının üyelikleri pasifleşti: userId={} üyelik={} iptalEdilenDavet={}",
                userId, memberships.size(), cancelled);
        return memberships.size();
    }

    private void handOver(ExpenseGroup group, Long formerOwnerId, Instant now) {
        Optional<GroupMember> next = memberRepository
                .findByGroupIdAndStatusOrderByJoinedAt(group.getId(), MemberStatus.ACTIVE).stream()
                .filter(m -> !m.getUserId().equals(formerOwnerId))
                .findFirst();
        if (next.isPresent()) {
            next.get().promoteToOwner();
            group.changeOwner(next.get().getUserId());
            log.info("Sahiplik otomatik devredildi (hesap kapatıldı): groupId={} {} → {}", group.getId(),
                    formerOwnerId, next.get().getUserId());
            return;
        }
        if (group.isActive()) {
            group.archive();
        }
        int cancelled = invitationRepository.cancelPending(group.getId(), now);
        log.info("Grupta aktif üye kalmadı, grup arşivlendi: groupId={} iptalEdilenDavet={}", group.getId(), cancelled);
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
