package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.GROUP_ALREADY_OWNER;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_BALANCE_NOT_ZERO;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_NEW_OWNER_NOT_MEMBER;
import static com.cuzdan.group.exception.GroupErrorCode.GROUP_PENDING_SETTLEMENTS;

import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.request.GroupRequest;
import com.cuzdan.group.dto.response.GroupResponse;
import com.cuzdan.group.dto.response.InviteCodeResponse;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.entity.MemberStatus;
import com.cuzdan.group.entity.SettlementStatus;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupInvitationRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.repository.GroupMemberRepository.MemberCount;
import com.cuzdan.group.repository.SettlementRepository;
import com.cuzdan.group.service.UserDirectory.UserSnapshot;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gruplar (plan §8.3): oluşturma, gruplarım, detay, düzenleme, arşivleme, sahiplik devri, davet kodu yenileme.
 * Her işlem GroupAccessService ile başlar; burada yalnızca iş kuralları vardır.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupService {

    private final ExpenseGroupRepository groupRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupInvitationRepository invitationRepository;
    private final SettlementRepository settlementRepository;
    private final GroupAccessService access;
    private final GroupBalanceService balances;
    private final InviteCodeGenerator inviteCodes;
    private final UserDirectory userDirectory;
    private final Clock clock;

    /** Aktif üyesi olduğum gruplar (arşivliler sonda) ve her birinde benim bakiyem. Grup sayısından bağımsız 3 sorgu. */
    @Transactional(readOnly = true)
    public List<GroupResponse> myGroups(Long userId) {
        List<GroupMember> memberships = memberRepository.findMyMemberships(userId);
        if (memberships.isEmpty()) {
            return List.of();
        }
        List<Long> groupIds = memberships.stream().map(m -> m.getGroup().getId()).toList();
        Map<Long, Long> counts = memberCounts(groupIds);
        Map<Long, BigDecimal> myBalances = balances.balancesOf(userId, groupIds);
        return memberships.stream()
                .map(m -> toResponse(m, counts.getOrDefault(m.getGroup().getId(), 0L),
                        myBalances.getOrDefault(m.getGroup().getId(), GroupBalanceService.ZERO)))
                .toList();
    }

    /** Oluşturan OWNER olur; davet kodu hemen üretilir. */
    @Transactional
    public GroupResponse create(CurrentUser user, GroupRequest request) {
        ExpenseGroup group = groupRepository.save(new ExpenseGroup(request.name().strip(),
                blankToNull(request.description()), user.id(), inviteCodes.generateUnique()));
        UserSnapshot me = userDirectory.snapshotOf(user);
        GroupMember owner = memberRepository.save(new GroupMember(group, user.id(), MemberRole.OWNER,
                me.displayName(), me.email(), clock.instant()));
        log.info("Grup oluşturuldu: groupId={}, ownerId={}", group.getId(), user.id());
        return toResponse(owner, 1, GroupBalanceService.ZERO);
    }

    @Transactional(readOnly = true)
    public GroupResponse detail(Long groupId, Long userId) {
        return describe(access.requireMember(groupId, userId));
    }

    @Transactional
    public GroupResponse update(Long groupId, Long userId, GroupRequest request) {
        GroupMember owner = access.requireOwner(groupId, userId);
        owner.getGroup().rename(request.name().strip(), blankToNull(request.description()));
        return describe(owner);
    }

    /**
     * Arşivleme (DELETE ucu): grup silinmez, salt okunur olur; geçmiş harcamalar ve bakiyeler görünmeye devam eder.
     * Koşullar: onay bekleyen ödeme yok ve herkesin bakiyesi 0. Bekleyen davetler iptal edilir.
     */
    @Transactional
    public void archive(Long groupId, Long userId) {
        ExpenseGroup group = access.requireOwner(groupId, userId).getGroup();
        access.lockForWrite(group); // eşzamanlı harcama bakiye kontrolüyle arşiv arasına giremesin
        if (settlementRepository.existsByGroupIdAndStatus(groupId, SettlementStatus.PENDING)) {
            throw new BusinessException(GROUP_PENDING_SETTLEMENTS);
        }
        if (!balances.allSettled(groupId)) {
            throw new BusinessException(GROUP_BALANCE_NOT_ZERO);
        }
        group.archive();
        int cancelled = invitationRepository.cancelPending(groupId, clock.instant());
        log.info("Grup arşivlendi: groupId={}, iptal edilen davet={}", groupId, cancelled);
    }

    /**
     * Sahipliği aktif bir üyeye devreder. Sıra önemli: veritabanında "grupta tek aktif OWNER" UNIQUE'i
     * (active_owner_group_id) satır satır anında denetlenir. Önce eski sahip MEMBER yapılıp flush edilir,
     * sonra yeni sahip yükseltilir; tersi sırada ara durumda iki OWNER olur ve UNIQUE ihlali alınırdı.
     *
     * @return isteği yapanın (artık MEMBER) gözünden grup: davet kodu artık null
     */
    @Transactional
    public GroupResponse transferOwnership(Long groupId, Long userId, Long newOwnerId) {
        GroupMember current = access.requireOwner(groupId, userId);
        if (newOwnerId.equals(userId)) {
            throw new BusinessException(GROUP_ALREADY_OWNER);
        }
        GroupMember next = memberRepository.findByGroupIdAndUserId(groupId, newOwnerId)
                .filter(m -> m.getStatus() == MemberStatus.ACTIVE)
                .orElseThrow(() -> new BusinessException(GROUP_NEW_OWNER_NOT_MEMBER));

        current.demoteToMember();
        memberRepository.flush();
        next.promoteToOwner();
        current.getGroup().changeOwner(newOwnerId);
        log.info("Sahiplik devredildi: groupId={}, {} → {}", groupId, userId, newOwnerId);
        return describe(current);
    }

    /** Yeni kod üretilir; eski kod artık hiçbir grupla eşleşmez. */
    @Transactional
    public InviteCodeResponse regenerateInviteCode(Long groupId, Long userId) {
        ExpenseGroup group = access.requireOwner(groupId, userId).getGroup();
        group.changeInviteCode(inviteCodes.generateUnique());
        return new InviteCodeResponse(group.getInviteCode());
    }

    // ---------- yardımcılar ----------

    /** Üyenin gözünden grup (rolüne göre davet kodu, kendi bakiyesi); katılma uçları da kullanır. */
    @Transactional(readOnly = true)
    public GroupResponse describe(GroupMember member) {
        Long groupId = member.getGroup().getId();
        long count = memberCounts(List.of(groupId)).getOrDefault(groupId, 0L);
        BigDecimal balance = balances.netBalances(groupId).getOrDefault(member.getUserId(), GroupBalanceService.ZERO);
        return toResponse(member, count, balance);
    }

    private Map<Long, Long> memberCounts(Collection<Long> groupIds) {
        return memberRepository.countActiveMembers(groupIds).stream()
                .collect(Collectors.toMap(MemberCount::getGroupId, MemberCount::getMemberCount));
    }

    /** Davet kodu yalnızca OWNER'a: MEMBER yanıtında alan null (plan §13.1). */
    private static GroupResponse toResponse(GroupMember member, long memberCount, BigDecimal myBalance) {
        ExpenseGroup g = member.getGroup();
        return new GroupResponse(g.getId(), g.getName(), g.getDescription(), g.getStatus(), g.getCurrency(),
                g.getOwnerId(), member.getRole(), memberCount, myBalance,
                member.isOwner() ? g.getInviteCode() : null, g.getCreatedAt());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
