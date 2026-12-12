package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_EXCEEDS_DEBT;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_NOT_DEBTOR;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_NOT_FOUND;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_NOT_PENDING;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_RECIPIENT_NOT_CREDITOR;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_RECIPIENT_NOT_MEMBER;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_RESPOND_FORBIDDEN;
import static com.cuzdan.group.exception.GroupErrorCode.SETTLEMENT_SELF;

import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.web.PageResponse;
import com.cuzdan.group.dto.request.SettlementRequest;
import com.cuzdan.group.dto.response.SettlementResponse;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.Settlement;
import com.cuzdan.group.entity.SettlementStatus;
import com.cuzdan.group.event.GroupSettlementCreatedEvent;
import com.cuzdan.group.event.GroupSettlementRespondedEvent;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.repository.SettlementRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Borç kapatma (plan §8.3, karar K9: alacaklı onaylasın). Akış:
 * <ol>
 *   <li>Borçlu "ödedim" der → PENDING. Bakiye değişmez.</li>
 *   <li>Alacaklı onaylar → CONFIRMED, bakiyeye girer (önbellek commit sonrası silinir) ya da reddeder → REJECTED.</li>
 * </ol>
 * Para uygulama dışında (elden, havale) el değiştirir; uygulama yalnızca kaydını tutar. Bu yüzden onay yalnızca
 * parayı alan kişidedir (OWNER dahil başkası onaylayamaz).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementService {

    private final SettlementRepository settlementRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupAccessService access;
    private final GroupBalanceService balances;
    private final BalanceQuery balanceQuery;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** Ödeme geçmişi (arşivli grupta da okunur); {@code status} boşsa hepsi. */
    @Transactional(readOnly = true)
    public PageResponse<SettlementResponse> list(Long groupId, Long userId, SettlementStatus status,
                                                 Pageable pageable) {
        access.requireMember(groupId, userId);
        Pageable sorted = SortWhitelist.SETTLEMENTS.sanitize(pageable);
        Page<Settlement> page = status == null
                ? settlementRepository.findByGroupId(groupId, sorted)
                : settlementRepository.findByGroupIdAndStatus(groupId, status, sorted);
        Map<Long, String> names = names(groupId);
        return PageResponse.of(page, s -> toResponse(s, userId, names));
    }

    /**
     * Borçlu ödeme bildirir. Tutar sınırı iki taraftan hesaplanır:
     * <pre>
     *   kalan borcum    = |bakiyem|        − onay bekleyen gönderdiklerim
     *   kalan alacağı   = alıcının bakiyesi − ona gelen onay bekleyenler
     *   en fazla        = min(kalan borcum, kalan alacağı)
     * </pre>
     * Onay bekleyenler düşülür: aynı borç iki kez bildirilip ikisi de onaylanırsa borçlu alacaklıya dönerdi.
     * Alıcının alacağıyla da sınırlanır: A 100 borçlu ama B'nin alacağı 30 ise B'ye 100 ödemek B'yi 70 borçlu
     * yapardı; A kalanını asıl alacaklılara ödemeli (sadeleştirme listesi bunu gösterir).
     * <p>
     * Bakiyeler kilit altında DB'den okunur (önbellekten değil).
     */
    @Transactional
    public SettlementResponse create(Long groupId, Long userId, SettlementRequest request) {
        GroupMember me = access.requireActiveGroupMember(groupId, userId);
        ExpenseGroup group = me.getGroup();
        Long toUserId = request.toUserId();
        if (toUserId.equals(userId)) {
            throw new BusinessException(SETTLEMENT_SELF);
        }
        memberRepository.findByGroupIdAndUserId(groupId, toUserId)
                .filter(GroupMember::isActive)
                .orElseThrow(() -> new BusinessException(SETTLEMENT_RECIPIENT_NOT_MEMBER));
        access.lockForWrite(group);

        Map<Long, BigDecimal> current = balances.freshBalances(groupId);
        BigDecimal myBalance = current.getOrDefault(userId, BigDecimal.ZERO);
        BigDecimal theirBalance = current.getOrDefault(toUserId, BigDecimal.ZERO);
        if (myBalance.signum() >= 0) {
            throw new BusinessException(SETTLEMENT_NOT_DEBTOR);
        }
        if (theirBalance.signum() <= 0) {
            throw new BusinessException(SETTLEMENT_RECIPIENT_NOT_CREDITOR);
        }
        BigDecimal myRemainingDebt = myBalance.negate().subtract(settlementRepository.sumPendingFrom(groupId, userId));
        BigDecimal theirRemainingCredit = theirBalance.subtract(settlementRepository.sumPendingTo(groupId, toUserId));
        BigDecimal max = myRemainingDebt.min(theirRemainingCredit).max(BigDecimal.ZERO);
        if (request.amount().compareTo(max) > 0) {
            throw new BusinessException(SETTLEMENT_EXCEEDS_DEBT, max);
        }

        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        Settlement settlement = settlementRepository.save(
                new Settlement(group, userId, toUserId, request.amount(), note));
        events.publishEvent(new GroupSettlementCreatedEvent(settlement.getId(), groupId, group.getName(), userId,
                me.getDisplayName(), toUserId, settlement.getAmount(), note));
        log.info("Ödeme bildirildi: groupId={}, settlementId={}, from={}, to={}, amount={}", groupId,
                settlement.getId(), userId, toUserId, settlement.getAmount());
        return toResponse(settlement, userId, names(groupId));
    }

    /**
     * Alacaklı onaylar: ödeme bakiyeye girer. Tutar onayda yeniden borçla karşılaştırılmaz: para zaten el
     * değiştirmiştir; arada bir harcama silinip borç azaldıysa onay gerçeği kaydeder, fark yeni bakiyede görünür
     * (gerekirse ters yönde ödenir).
     */
    @Transactional
    public SettlementResponse confirm(Long groupId, Long settlementId, Long userId) {
        Settlement settlement = respondable(groupId, settlementId, userId);
        settlement.confirm(clock.instant());
        balanceQuery.evict(groupId); // commit sonrası
        return responded(settlement, userId, true);
    }

    /** Alacaklı reddeder (para gelmedi). Bakiye değişmez. */
    @Transactional
    public SettlementResponse reject(Long groupId, Long settlementId, Long userId) {
        Settlement settlement = respondable(groupId, settlementId, userId);
        settlement.reject();
        return responded(settlement, userId, false);
    }

    /**
     * Ortak kontroller: aktif grup üyesi → (grup kilidi) → ödeme bu grupta (404) → isteği yapan alacaklı (403) →
     * PENDING (409).
     * <p>
     * Grup satırı ödeme OKUNMADAN ÖNCE kilitlenir: onay bakiyeyi değiştirir, ayrılma/arşivleme ile yarışmamalı; ayrıca
     * aynı anda gelen onay ve retten ikincisi kilidi aldığında ödemeyi commit edilmiş haliyle (artık PENDING değil)
     * okur ve anlaşılır bir 409 SETTLEMENT_NOT_PENDING alır. Ödeme kilitten önce okunsaydı bellekteki eski PENDING
     * ile devam eder, commit'te @Version çakışmasıyla genel 409 CONCURRENT_MODIFICATION alırdı.
     */
    private Settlement respondable(Long groupId, Long settlementId, Long userId) {
        GroupMember me = access.requireActiveGroupMember(groupId, userId);
        access.lockForWrite(me.getGroup());
        Settlement settlement = settlementRepository.findByIdAndGroupId(settlementId, groupId)
                .orElseThrow(() -> new ResourceNotFoundException(SETTLEMENT_NOT_FOUND));
        if (!settlement.getToUserId().equals(userId)) {
            throw new ForbiddenException(SETTLEMENT_RESPOND_FORBIDDEN);
        }
        if (!settlement.isPending()) {
            throw new ConflictException(SETTLEMENT_NOT_PENDING);
        }
        return settlement;
    }

    private SettlementResponse responded(Settlement settlement, Long userId, boolean confirmed) {
        Long groupId = settlement.getGroup().getId();
        Map<Long, String> names = names(groupId);
        events.publishEvent(new GroupSettlementRespondedEvent(settlement.getId(), groupId,
                settlement.getGroup().getName(), settlement.getFromUserId(), userId, names.get(userId),
                settlement.getAmount(), confirmed));
        log.info("Ödeme {}: groupId={}, settlementId={}", confirmed ? "onaylandı" : "reddedildi", groupId,
                settlement.getId());
        return toResponse(settlement, userId, names);
    }

    private SettlementResponse toResponse(Settlement s, Long userId, Map<Long, String> names) {
        return new SettlementResponse(s.getId(), s.getFromUserId(), names.get(s.getFromUserId()), s.getToUserId(),
                names.get(s.getToUserId()), s.getAmount(), s.getNote(), s.getStatus(), s.getCreatedAt(),
                s.getConfirmedAt(), s.isPending() && s.getToUserId().equals(userId));
    }

    /** Ayrılmış üyeler dahil: geçmiş ödemelerde ad görünür. */
    private Map<Long, String> names(Long groupId) {
        List<GroupMember> members = memberRepository.findByGroupId(groupId);
        return members.stream().collect(Collectors.toMap(GroupMember::getUserId, GroupMember::getDisplayName));
    }
}
