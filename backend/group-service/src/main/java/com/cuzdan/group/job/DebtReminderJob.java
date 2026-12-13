package com.cuzdan.group.job;

import com.cuzdan.group.event.DebtReminderEvent;
import com.cuzdan.group.event.DebtReminderEvent.GroupDebt;
import com.cuzdan.group.repository.BalanceRepository;
import com.cuzdan.group.repository.BalanceRepository.NetBalanceRow;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.ExpenseGroupRepository.GroupRef;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.repository.SettlementRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Her Pazartesi 10:00 (plan §12): aktif bir grupta borcu olan aktif üyelere hatırlatma ({@link DebtReminderEvent}).
 * <p>
 * Kalan borç = |net bakiye| − kullanıcının o grupta gönderdiği, onay bekleyen ödemeler. "Ödedim" diye bildirip
 * alacaklının onayını bekleyen birine aynı borç tekrar hatırlatılmaz (5.10'daki üst sınırla aynı hesap).
 * <p>
 * Gruplar {@link #batchSize}'lık parçalarla, kimliğe göre sırayla (keyset) okunur: parça başına 3 sorgu (bakiyeler,
 * aktif üyeler, bekleyen ödemeler), toplamda grup sayısından bağımsız olarak az sayıda sorgu ve sınırlı bellek.
 * Bakiyeler DB'den okunur, önbellekten değil: bir haftada bir çalışan işin 30 dakikalık önbelleğe ihtiyacı yok,
 * yanlış bir hatırlatma ise kullanıcıya doğrudan görünür.
 * <p>
 * Okuma transaction'ı içinde çalışır: olaylar commit sonrası dinleyicilere ulaşır (GroupEventLogger, Faz 6'da
 * RabbitMQ). Cron'u {@link JobScheduler} tetikler.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DebtReminderJob {

    public static final String NAME = "debtReminderJob";
    static final int DEFAULT_BATCH_SIZE = 500;
    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final ExpenseGroupRepository groupRepository;
    private final BalanceRepository balanceRepository;
    private final GroupMemberRepository memberRepository;
    private final SettlementRepository settlementRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** Final değil: testler parça sınırlarını küçük bir değerle dener. */
    private int batchSize = DEFAULT_BATCH_SIZE;

    /**
     * @return hatırlatma gönderilen kullanıcı sayısı; kilit başka bir kopyadaysa ShedLock metodu çalıştırmaz ve
     *         {@code null} döner
     */
    @SchedulerLock(name = NAME, lockAtLeastFor = "PT1M")
    @Transactional(readOnly = true)
    public Integer run() {
        long started = System.nanoTime();
        // TreeMap: olaylar kullanıcı kimliği sırasıyla yayınlanır (log'lar ve testler deterministik)
        Map<Long, List<GroupDebt>> debtsByUser = new TreeMap<>();
        int groupCount = 0;
        long afterId = 0;
        List<GroupRef> batch;
        do {
            batch = groupRepository.findActiveAfter(afterId, Limit.of(batchSize));
            if (!batch.isEmpty()) {
                collectDebts(batch, debtsByUser);
                groupCount += batch.size();
                afterId = batch.getLast().getId();
            }
        } while (batch.size() == batchSize);

        debtsByUser.forEach((userId, debts) -> {
            debts.sort(Comparator.comparing(GroupDebt::amount).reversed().thenComparing(GroupDebt::groupId));
            eventPublisher.publishEvent(new DebtReminderEvent(userId, List.copyOf(debts)));
        });
        log.info("Job bitti: {} groups={} reminded={} süre={}ms", NAME, groupCount, debtsByUser.size(),
                (System.nanoTime() - started) / 1_000_000);
        return debtsByUser.size();
    }

    /** Bir parçadaki grupların borçlu aktif üyelerini {@code debtsByUser}'a ekler. */
    private void collectDebts(List<GroupRef> groups, Map<Long, List<GroupDebt>> debtsByUser) {
        Map<Long, GroupRef> byId = groups.stream().collect(Collectors.toMap(GroupRef::getId, Function.identity()));
        Set<MemberKey> activeMembers = memberRepository.findActiveMemberRefs(byId.keySet()).stream()
                .map(m -> new MemberKey(m.getGroupId(), m.getUserId()))
                .collect(Collectors.toSet());
        Map<MemberKey, BigDecimal> pendingFrom = new HashMap<>();
        settlementRepository.sumPendingFromByGroup(byId.keySet())
                .forEach(p -> pendingFrom.put(new MemberKey(p.getGroupId(), p.getUserId()), p.getTotal()));

        for (NetBalanceRow row : balanceRepository.netBalances(byId.keySet())) {
            MemberKey key = new MemberKey(row.getGroupId(), row.getUserId());
            if (row.getBalance().signum() >= 0 || !activeMembers.contains(key)) {
                continue;
            }
            BigDecimal remaining = row.getBalance().negate().subtract(pendingFrom.getOrDefault(key, ZERO));
            if (remaining.signum() <= 0) {
                continue;
            }
            GroupRef group = byId.get(row.getGroupId());
            debtsByUser.computeIfAbsent(row.getUserId(), id -> new ArrayList<>())
                    .add(new GroupDebt(group.getId(), group.getName(), remaining.setScale(2), group.getCurrency()));
        }
    }

    /** (grup, kullanıcı) çifti: record olduğu için equals/hashCode hazır, Map/Set anahtarı olabilir. */
    private record MemberKey(Long groupId, Long userId) {
    }
}
