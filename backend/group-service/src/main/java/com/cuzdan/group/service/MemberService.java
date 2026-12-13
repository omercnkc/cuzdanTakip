package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.GROUP_BALANCE_NOT_ZERO;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_CANNOT_REMOVE_SELF;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_MEMBER_NOT_FOUND;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_OWNER_MUST_TRANSFER;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_PENDING_SETTLEMENTS;

import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.group.dto.response.MemberResponse;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberStatus;
import com.cuzdan.group.event.GroupMemberLeftEvent;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.repository.SettlementRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Üyeler (plan §8.3): listeleme, çıkarma (OWNER), ayrılma. Çıkarma ve ayrılmada ilgili üyenin bakiyesi 0 olmalı
 * ve borçlu/alacaklı olduğu onay bekleyen ödeme bulunmamalı: aksi halde gruptan çıkan biri borcunu da götürürdü.
 * Üyelik satırı silinmez, LEFT olur; geçmiş harcamalarda adı görünmeye devam eder.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberService {

    /** Önce OWNER, sonra katılma sırası. */
    private static final Comparator<GroupMember> OWNER_FIRST = Comparator
            .comparing((GroupMember m) -> !m.isOwner())
            .thenComparing(GroupMember::getJoinedAt)
            .thenComparing(GroupMember::getUserId);

    private final GroupMemberRepository memberRepository;
    private final SettlementRepository settlementRepository;
    private final GroupAccessService access;
    private final GroupBalanceService balances;
    private final ApplicationEventPublisher events;

    /** Aktif üyeler ve bakiyeleri (arşivli grupta da okunur). Üye sayısından bağımsız 3 sorgu. */
    @Transactional(readOnly = true)
    public List<MemberResponse> members(Long groupId, Long userId) {
        access.requireMember(groupId, userId);
        Map<Long, BigDecimal> balanceByUser = balances.netBalances(groupId);
        return memberRepository.findByGroupIdAndStatusOrderByJoinedAt(groupId, MemberStatus.ACTIVE).stream()
                .sorted(OWNER_FIRST)
                .map(m -> new MemberResponse(m.getUserId(), m.getDisplayName(), m.getEmail(), m.getRole(),
                        m.getJoinedAt(), balanceByUser.getOrDefault(m.getUserId(), GroupBalanceService.ZERO)))
                .toList();
    }

    /** OWNER bir üyeyi çıkarır. Kendini çıkaramaz (önce devir). */
    @Transactional
    public void remove(Long groupId, Long targetUserId, Long userId) {
        GroupMember owner = access.requireOwner(groupId, userId);
        access.lockForWrite(owner.getGroup()); // bakiye kontrolüyle LEFT arasına harcama giremesin
        if (targetUserId.equals(userId)) {
            throw new BusinessException(GROUP_CANNOT_REMOVE_SELF);
        }
        GroupMember target = memberRepository.findByGroupIdAndUserId(groupId, targetUserId)
                .filter(GroupMember::isActive)
                .orElseThrow(() -> new ResourceNotFoundException(GROUP_MEMBER_NOT_FOUND));
        ensureSettled(groupId, targetUserId);
        target.leave();
        publishLeft(owner.getGroup(), target, userId, GroupMemberLeftEvent.REASON_REMOVED);
    }

    /** Üye kendi isteğiyle ayrılır. OWNER önce sahipliği devretmeli. Arşivli grup salt okunur (409). */
    @Transactional
    public void leave(Long groupId, Long userId) {
        GroupMember me = access.requireActiveGroupMember(groupId, userId);
        access.lockForWrite(me.getGroup());
        if (me.isOwner()) {
            throw new BusinessException(GROUP_OWNER_MUST_TRANSFER);
        }
        ensureSettled(groupId, userId);
        me.leave();
        publishLeft(me.getGroup(), me, null, GroupMemberLeftEvent.REASON_LEFT);
    }

    /** Önce bekleyen ödeme (onaylanınca bakiyeyi değiştirirdi), sonra bakiye. */
    private void ensureSettled(Long groupId, Long userId) {
        if (settlementRepository.existsPendingInvolving(groupId, userId)) {
            throw new BusinessException(GROUP_PENDING_SETTLEMENTS);
        }
        BigDecimal balance = balances.freshBalances(groupId).getOrDefault(userId, BigDecimal.ZERO); // önbellek değil, DB
        if (balance.signum() != 0) {
            throw new BusinessException(GROUP_BALANCE_NOT_ZERO);
        }
    }

    private void publishLeft(ExpenseGroup group, GroupMember member, Long removedBy, String reason) {
        // Üyelik LEFT'e çekildi; sorgu öncesi otomatik flush sayesinde kalan aktif üyeler döner
        List<Long> remaining = memberRepository.findByGroupIdAndStatusOrderByJoinedAt(group.getId(), MemberStatus.ACTIVE)
                .stream().map(GroupMember::getUserId).filter(id -> !id.equals(member.getUserId())).toList();
        events.publishEvent(new GroupMemberLeftEvent(group.getId(), group.getName(), member.getUserId(),
                member.getDisplayName(), removedBy, reason, remaining));
        log.info("Üye gruptan çıktı: groupId={}, userId={}, neden={}", group.getId(), member.getUserId(), reason);
    }
}
