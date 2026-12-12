package com.cuzdan.group.service;

import com.cuzdan.group.dto.response.MemberBalanceResponse;
import com.cuzdan.group.dto.response.TransferResponse;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.repository.BalanceRepository;
import com.cuzdan.group.repository.BalanceRepository.NetBalanceRow;
import com.cuzdan.group.repository.GroupMemberRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Net bakiyeler (formül {@link BalanceRepository}'de) ve borç sadeleştirme (plan §8.3, 5.9).
 * <p>
 * Ekranlar önbellekten ({@link BalanceQuery#cached}), kurallar DB'den ({@link #freshBalances}) okur.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupBalanceService {

    /** Para alanlarıyla aynı ölçek: JSON'da 0 değil 0.00 görünür. */
    public static final BigDecimal ZERO = new BigDecimal("0.00");

    private final BalanceRepository balanceRepository;
    private final BalanceQuery balanceQuery;
    private final GroupMemberRepository memberRepository;
    private final GroupAccessService access;

    // ---------- uç noktalar ----------

    /**
     * GET /balances: aktif üyeler ve bakiyesi sıfır olmayan herkes (ayrılmış biri normalde 0'dır, ama veri bir
     * şekilde tutarsızsa gizlenmez). Önce en büyük alacaklı, en sonda en büyük borçlu.
     */
    public List<MemberBalanceResponse> balances(Long groupId, Long userId) {
        access.requireMember(groupId, userId);
        Map<Long, BigDecimal> balances = netBalances(groupId);
        return memberRepository.findByGroupId(groupId).stream()
                .filter(m -> m.isActive() || balances.getOrDefault(m.getUserId(), ZERO).signum() != 0)
                .map(m -> new MemberBalanceResponse(m.getUserId(), m.getDisplayName(),
                        balances.getOrDefault(m.getUserId(), ZERO), m.isActive()))
                .sorted(Comparator.comparing(MemberBalanceResponse::balance, Comparator.reverseOrder())
                        .thenComparing(MemberBalanceResponse::userId))
                .toList();
    }

    /** GET /balances/simplified: "kim kime ne kadar ödemeli", en büyük ödeme önce. */
    public List<TransferResponse> simplified(Long groupId, Long userId) {
        access.requireMember(groupId, userId);
        Map<Long, String> names = memberRepository.findByGroupId(groupId).stream()
                .collect(Collectors.toMap(GroupMember::getUserId, GroupMember::getDisplayName));
        Function<Long, String> name = id -> names.getOrDefault(id, "Kullanıcı #" + id);
        return DebtSimplifier.simplify(netBalances(groupId)).stream()
                .map(t -> new TransferResponse(t.fromUserId(), name.apply(t.fromUserId()), t.toUserId(),
                        name.apply(t.toUserId()), t.amount()))
                .toList();
    }

    // ---------- diğer servisler için ----------

    /** Ekran için (önbellekli): userId → bakiye; listede olmayanın bakiyesi 0. */
    public Map<Long, BigDecimal> netBalances(Long groupId) {
        return balanceQuery.cached(groupId).toMap();
    }

    /** Kural için (her zaman DB): arşivleme, ayrılma, üye çıkarma; çağıran grup satırını kilitlemiş olmalı. */
    public Map<Long, BigDecimal> freshBalances(Long groupId) {
        return balanceQuery.fresh(groupId).toMap();
    }

    /** Tüm bakiyeler sıfır mı? (arşivleme koşulu; DB'den) */
    public boolean allSettled(Long groupId) {
        return freshBalances(groupId).values().stream().allMatch(balance -> balance.signum() == 0);
    }

    /** Bir kullanıcının birden çok gruptaki bakiyesi (groupId → bakiye), tek sorguda (önbelleksiz). */
    public Map<Long, BigDecimal> balancesOf(Long userId, Collection<Long> groupIds) {
        Map<Long, BigDecimal> result = new HashMap<>();
        if (groupIds.isEmpty()) {
            return result; // "IN ()" geçersiz SQL olurdu
        }
        for (NetBalanceRow row : balanceRepository.netBalances(groupIds)) {
            if (row.getUserId().equals(userId)) {
                result.put(row.getGroupId(), row.getBalance());
            }
        }
        return result;
    }
}
