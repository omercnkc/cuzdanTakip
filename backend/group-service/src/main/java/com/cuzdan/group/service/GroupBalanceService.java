package com.cuzdan.group.service;

import com.cuzdan.group.repository.BalanceRepository;
import com.cuzdan.group.repository.BalanceRepository.NetBalanceRow;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Net bakiyeler (formül {@link BalanceRepository}'de). 5.9'da sadeleştirme ("kim kime ne kadar") ve Redis cache
 * bunun üzerine eklenecek; 5.3'te arşivleme kuralı ve kartlardaki "benim bakiyem" için gerekiyor.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupBalanceService {

    /** Para alanlarıyla aynı ölçek: JSON'da 0 değil 0.00 görünür. */
    public static final BigDecimal ZERO = new BigDecimal("0.00");

    private final BalanceRepository balanceRepository;

    /** Gruptaki hareketi olan üyelerin bakiyeleri (userId → bakiye); listede olmayanın bakiyesi 0. */
    public Map<Long, BigDecimal> netBalances(Long groupId) {
        Map<Long, BigDecimal> result = new HashMap<>();
        for (NetBalanceRow row : balanceRepository.netBalances(List.of(groupId))) {
            result.put(row.getUserId(), row.getBalance());
        }
        return result;
    }

    /** Tüm bakiyeler sıfır mı? (arşivleme koşulu) */
    public boolean allSettled(Long groupId) {
        return netBalances(groupId).values().stream().allMatch(balance -> balance.signum() == 0);
    }

    /** Bir kullanıcının birden çok gruptaki bakiyesi (groupId → bakiye), tek sorguda. */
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
