package com.cuzdan.budget.service;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.dto.response.BudgetStatusResponse;
import com.cuzdan.budget.dto.response.DashboardSummaryResponse;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.mapper.BillMapper;
import com.cuzdan.budget.mapper.SubscriptionMapper;
import com.cuzdan.budget.mapper.TransactionMapper;
import com.cuzdan.budget.repository.BillRepository;
import com.cuzdan.budget.repository.ReportRepository;
import com.cuzdan.budget.repository.ReportRows.MonthTotal;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.cuzdan.budget.config.CacheNames;
import com.cuzdan.budget.config.UserScopedKeyGenerator;
import org.springframework.cache.annotation.Cacheable;

/**
 * Dashboard özeti (4.2): KPI'lar, bütçe çubukları, yaklaşan ödemeler ve son işlemler tek istekte. Her parça tek
 * sorgu (toplamlar, bütçeler + harcama, abonelikler, faturalar, son işlemler): kayıt sayısından bağımsız 6 sorgu.
 * <p>
 * Buradaki sonuç önbelleğe girer ve {@code groupSummary} içermez; grup özeti her istekte {@link GroupSummaryService}
 * ile ayrıca alınır ve {@link com.cuzdan.budget.controller.DashboardController} tarafından eklenir.
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    /** "Yaklaşan" penceresi (plan §14.2 #2): bugün dahil 7 gün sonrasına kadar. */
    public static final int UPCOMING_DAYS = 7;

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final ReportRepository reportRepository;
    private final TransactionRepository transactionRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final BillRepository billRepository;
    private final BudgetService budgetService;
    private final TransactionMapper transactionMapper;
    private final SubscriptionMapper subscriptionMapper;
    private final BillMapper billMapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.DASHBOARD, keyGenerator = UserScopedKeyGenerator.NAME)
    public DashboardSummaryResponse summary(Long userId, YearMonth period) {
        LocalDate today = TimeConfig.today(clock);
        YearMonth month = period != null ? period : YearMonth.from(today);
        LocalDate until = today.plusDays(UPCOMING_DAYS);

        BigDecimal income = ZERO;
        BigDecimal expense = ZERO;
        for (MonthTotal row : reportRepository.sumByMonth(userId, month.atDay(1), month.atEndOfMonth())) {
            if (row.getType() == TransactionType.INCOME) {
                income = row.getTotal().setScale(2);
            } else {
                expense = row.getTotal().setScale(2);
            }
        }

        List<BudgetStatusResponse> budgets = budgetService.status(userId, month);
        BigDecimal budgetUsage = budgets.stream()
                .filter(b -> b.category() == null)
                .map(BudgetStatusResponse::percent)
                .findFirst()
                .orElse(null);

        return new DashboardSummaryResponse(
                month,
                income,
                expense,
                income.subtract(expense),
                budgetUsage,
                budgets,
                subscriptionRepository.findUpcoming(userId, SubscriptionStatus.ACTIVE, until).stream()
                        .map(subscriptionMapper::toResponse).toList(),
                billRepository.findUnpaidDueBy(userId, until).stream().map(billMapper::toResponse).toList(),
                transactionRepository.findTop5ByUserIdOrderByTransactionDateDescIdDesc(userId).stream()
                        .map(transactionMapper::toResponse).toList(),
                null);
    }
}
