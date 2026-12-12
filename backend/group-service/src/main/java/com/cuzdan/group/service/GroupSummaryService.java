package com.cuzdan.group.service;

import com.cuzdan.group.dto.response.BalanceSummaryResponse;
import com.cuzdan.group.dto.response.GroupStatsResponse;
import com.cuzdan.group.dto.response.MySummaryResponse;
import com.cuzdan.group.dto.response.MySummaryResponse.GroupAmount;
import com.cuzdan.group.dto.response.MySummaryResponse.GroupBalance;
import com.cuzdan.group.dto.response.MySummaryResponse.PersonBalance;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.GroupStatus;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.service.DebtSimplifier.Transfer;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gruplar arası özetler: kullanıcının kendi özeti (plan §8.3), servisler arası bakiye özeti (S3, S8) ve admin
 * istatistiği (S7).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupSummaryService {

    private static final BigDecimal ZERO = GroupBalanceService.ZERO;

    private final GroupMemberRepository memberRepository;
    private final ExpenseGroupRepository groupRepository;
    private final GroupExpenseRepository expenseRepository;
    private final GroupBalanceService balances;

    /**
     * Tüm aktif gruplarımdaki durum. Bakiyeler tek sorguda gelir (balancesOf); kişi dökümü yalnızca bakiyemin sıfır
     * olmadığı gruplar için, o grubun sadeleştirilmiş ödeme listesinden çıkarılır ("Ali'ye 50 borçlusun"). Böylece
     * özet ile grup sayfasındaki "kim kime" listesi her zaman aynı kişileri ve tutarları gösterir.
     */
    public MySummaryResponse mySummary(Long userId) {
        List<ExpenseGroup> groups = activeGroups(userId);
        Map<Long, BigDecimal> myBalances = balances.balancesOf(userId, groups.stream().map(ExpenseGroup::getId).toList());

        List<ExpenseGroup> unsettled = groups.stream()
                .filter(g -> myBalances.getOrDefault(g.getId(), ZERO).signum() != 0)
                .sorted(Comparator.comparing((ExpenseGroup g) -> myBalances.get(g.getId()).abs()).reversed()
                        .thenComparing(ExpenseGroup::getId))
                .toList();
        List<GroupBalance> groupBalances = unsettled.stream()
                .map(g -> new GroupBalance(g.getId(), g.getName(), myBalances.get(g.getId()).setScale(2)))
                .toList();

        BigDecimal owed = owed(myBalances.values());
        BigDecimal receivable = receivable(myBalances.values());
        return new MySummaryResponse(owed, receivable, receivable.subtract(owed), groups.size(), groupBalances,
                people(userId, unsettled));
    }

    /** S3/S8: her zaman DB'den (önbelleksiz); hesap kapatma kararı buna dayanır. */
    public BalanceSummaryResponse balanceSummary(Long userId) {
        List<ExpenseGroup> groups = activeGroups(userId);
        Map<Long, BigDecimal> myBalances = balances.balancesOf(userId, groups.stream().map(ExpenseGroup::getId).toList());
        return new BalanceSummaryResponse(owed(myBalances.values()), receivable(myBalances.values()), groups.size());
    }

    /** S7: yalnızca toplu sayılar. */
    public GroupStatsResponse stats() {
        return new GroupStatsResponse(groupRepository.count(), groupRepository.countByStatus(GroupStatus.ACTIVE),
                expenseRepository.countByDeletedAtIsNull());
    }

    // ---------- yardımcılar ----------

    /** Aktif üyesi olduğum ACTIVE gruplar (arşivli grupların bakiyesi kural gereği 0'dır). */
    private List<ExpenseGroup> activeGroups(Long userId) {
        return memberRepository.findMyMemberships(userId).stream()
                .map(GroupMember::getGroup)
                .filter(ExpenseGroup::isActive)
                .toList();
    }

    /**
     * Kişi dökümü: her grubun sadeleştirme listesinde beni içeren ödemeler, karşı tarafa göre toplanır.
     * Pozitif tutar: bana borçlu; negatif: ben borçluyum. Büyük tutar (mutlak değer) önce.
     */
    private List<PersonBalance> people(Long userId, List<ExpenseGroup> unsettled) {
        if (unsettled.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = new HashMap<>();
        memberRepository.findByGroupIdIn(unsettled.stream().map(ExpenseGroup::getId).toList())
                .forEach(m -> names.putIfAbsent(m.getUserId(), m.getDisplayName()));

        Map<Long, List<GroupAmount>> byPerson = new LinkedHashMap<>();
        for (ExpenseGroup group : unsettled) {
            for (Transfer t : DebtSimplifier.simplify(balances.netBalances(group.getId()))) {
                if (t.toUserId().equals(userId)) {
                    add(byPerson, t.fromUserId(), group, t.amount());
                } else if (t.fromUserId().equals(userId)) {
                    add(byPerson, t.toUserId(), group, t.amount().negate());
                }
            }
        }
        List<PersonBalance> result = new ArrayList<>();
        byPerson.forEach((personId, amounts) -> result.add(new PersonBalance(personId,
                names.getOrDefault(personId, "Kullanıcı #" + personId),
                amounts.stream().map(GroupAmount::amount).reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2),
                amounts)));
        result.sort(Comparator.comparing((PersonBalance p) -> p.amount().abs()).reversed()
                .thenComparing(PersonBalance::userId));
        return result;
    }

    private static void add(Map<Long, List<GroupAmount>> byPerson, Long personId, ExpenseGroup group,
                            BigDecimal amount) {
        byPerson.computeIfAbsent(personId, id -> new ArrayList<>())
                .add(new GroupAmount(group.getId(), group.getName(), amount.setScale(2)));
    }

    /** Negatif bakiyelerin mutlak değerleri toplamı. */
    private static BigDecimal owed(Iterable<BigDecimal> values) {
        BigDecimal sum = ZERO;
        for (BigDecimal v : values) {
            if (v.signum() < 0) {
                sum = sum.add(v.negate());
            }
        }
        return sum.setScale(2);
    }

    private static BigDecimal receivable(Iterable<BigDecimal> values) {
        BigDecimal sum = ZERO;
        for (BigDecimal v : values) {
            if (v.signum() > 0) {
                sum = sum.add(v);
            }
        }
        return sum.setScale(2);
    }
}
