package com.cuzdan.budget.service;

import com.cuzdan.budget.dto.response.BudgetStatusResponse.Level;
import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.event.MonthlySummaryReadyEvent;
import com.cuzdan.budget.event.MonthlySummaryReadyEvent.BudgetSummary;
import com.cuzdan.budget.event.MonthlySummaryReadyEvent.TopCategory;
import com.cuzdan.budget.repository.BudgetRepository;
import com.cuzdan.budget.repository.ReportRepository;
import com.cuzdan.budget.repository.ReportRows.UserCategoryTotal;
import com.cuzdan.budget.repository.ReportRows.UserTypeTotal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aylık özet hesabı (plan §12 MonthlySummaryJob, 4.4). Tüm kullanıcılar için 3 sorgu: tip toplamları, kategori
 * giderleri, bütçeler. Bütçe yüzdesi ve aşım kuralı BudgetService ile aynı (ekrandaki çubukla aynı sonuç).
 * <p>
 * "Aktif kullanıcı": o ay en az bir işlemi ya da bütçesi olan. budget-service kullanıcı listesini tutmaz; hiç
 * kaydı olmayan kullanıcıya "0 ₺ gelir, 0 ₺ gider" özeti göndermenin de anlamı yok.
 */
@Service
@RequiredArgsConstructor
public class MonthlySummaryService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final ReportRepository reportRepository;
    private final BudgetRepository budgetRepository;

    /** Kullanıcı id sırasıyla her aktif kullanıcının özeti. */
    @Transactional(readOnly = true)
    public List<MonthlySummaryReadyEvent> summarize(YearMonth month) {
        Map<Long, Totals> totals = new HashMap<>();
        for (UserTypeTotal row : reportRepository.sumByUserAndType(month.atDay(1), month.atEndOfMonth())) {
            totals.computeIfAbsent(row.getUserId(), id -> new Totals()).add(row);
        }
        Map<Long, List<UserCategoryTotal>> categories = reportRepository
                .sumExpensesByUserAndCategory(month.atDay(1), month.atEndOfMonth()).stream()
                .collect(Collectors.groupingBy(UserCategoryTotal::getUserId));
        Map<Long, List<Budget>> budgets = budgetRepository.findAllByPeriod(month.atDay(1)).stream()
                .collect(Collectors.groupingBy(Budget::getUserId));

        TreeSet<Long> users = new TreeSet<>(totals.keySet());
        users.addAll(budgets.keySet());

        List<MonthlySummaryReadyEvent> events = new ArrayList<>(users.size());
        for (Long userId : users) {
            Totals t = totals.getOrDefault(userId, new Totals());
            List<UserCategoryTotal> spent = categories.getOrDefault(userId, List.of());
            events.add(new MonthlySummaryReadyEvent(userId, month, t.income, t.expense, t.income.subtract(t.expense),
                    t.count, topCategory(spent, t.expense), budgetSummary(budgets.get(userId), spent, t.expense)));
        }
        return events;
    }

    /** En çok harcanan; eşitlikte ada göre (kararlı sonuç). */
    static TopCategory topCategory(List<UserCategoryTotal> spent, BigDecimal totalExpense) {
        return spent.stream()
                .max(Comparator.comparing(UserCategoryTotal::getTotal)
                        .thenComparing(UserCategoryTotal::getName, Comparator.reverseOrder()))
                .map(top -> new TopCategory(top.getCategoryId(), top.getName(), top.getTotal().setScale(2),
                        top.getTotal().multiply(HUNDRED).divide(totalExpense, 1, RoundingMode.HALF_UP)))
                .orElse(null);
    }

    static BudgetSummary budgetSummary(List<Budget> budgets, List<UserCategoryTotal> spent, BigDecimal totalExpense) {
        if (budgets == null || budgets.isEmpty()) {
            return null;
        }
        Map<Long, BigDecimal> byCategory = spent.stream()
                .collect(Collectors.toMap(UserCategoryTotal::getCategoryId, UserCategoryTotal::getTotal));
        int exceeded = 0;
        BigDecimal totalPercent = null;
        for (Budget budget : budgets) {
            BigDecimal amount = budget.getCategory() == null ? totalExpense
                    : byCategory.getOrDefault(budget.getCategory().getId(), BigDecimal.ZERO);
            if (BudgetService.level(amount, budget.getLimitAmount(), budget.getAlertThreshold()) == Level.EXCEEDED) {
                exceeded++;
            }
            if (budget.getCategory() == null) {
                totalPercent = BudgetService.percent(amount, budget.getLimitAmount());
            }
        }
        return new BudgetSummary(budgets.size(), exceeded, totalPercent);
    }

    private static final class Totals {
        private BigDecimal income = ZERO;
        private BigDecimal expense = ZERO;
        private int count;

        void add(UserTypeTotal row) {
            if (row.getType() == TransactionType.INCOME) {
                income = row.getTotal().setScale(2);
            } else {
                expense = row.getTotal().setScale(2);
            }
            count += row.getCount().intValue();
        }
    }
}
