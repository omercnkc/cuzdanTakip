package com.cuzdan.budget.service;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.dto.request.BudgetCreateRequest;
import com.cuzdan.budget.dto.request.BudgetUpdateRequest;
import com.cuzdan.budget.dto.response.BudgetCopyResponse;
import com.cuzdan.budget.dto.response.BudgetResponse;
import com.cuzdan.budget.dto.response.BudgetStatusResponse;
import com.cuzdan.budget.dto.response.BudgetStatusResponse.Level;
import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.BudgetMapper;
import com.cuzdan.budget.repository.BudgetRepository;
import com.cuzdan.budget.repository.CategorySpend;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aylık bütçe limitleri (plan §8.2).
 * <ul>
 *   <li>Bir ayda en fazla bir toplam bütçe ve her GİDER kategorisi için en fazla bir bütçe (409)</li>
 *   <li>Harcanan: o ayın tüm giderleri (kaynak ayırt edilmez); toplam bütçe tüm kategorileri kapsar</li>
 *   <li>Ay verilmezse içinde bulunulan ay (Europe/Istanbul)</li>
 * </ul>
 * Eşik uyarıları (last_alert_level) 3.6'da.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BudgetService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final BudgetRepository budgetRepository;
    private final TransactionRepository transactionRepository;
    private final ExpenseCategories expenseCategories;
    private final BudgetMapper budgetMapper;
    private final Clock clock;

    @Transactional(readOnly = true)
    public List<BudgetResponse> list(Long userId, YearMonth period) {
        return budgetRepository.findByPeriod(userId, orCurrent(period).atDay(1)).stream()
                .map(budgetMapper::toResponse)
                .toList();
    }

    /** Her bütçe için limit / harcanan / kalan / yüzde. Giderler tek gruplu sorguyla toplanır. */
    @Transactional(readOnly = true)
    public List<BudgetStatusResponse> status(Long userId, YearMonth period) {
        YearMonth month = orCurrent(period);
        List<Budget> budgets = budgetRepository.findByPeriod(userId, month.atDay(1));
        if (budgets.isEmpty()) {
            return List.of();
        }
        Map<Long, BigDecimal> spentByCategory = transactionRepository
                .sumExpensesByCategory(userId, month.atDay(1), month.atEndOfMonth()).stream()
                .collect(Collectors.toMap(CategorySpend::getCategoryId, CategorySpend::getTotal));
        BigDecimal totalSpent = spentByCategory.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);

        return budgets.stream().map(budget -> {
            BigDecimal spent = budget.getCategory() == null ? totalSpent
                    : spentByCategory.getOrDefault(budget.getCategory().getId(), BigDecimal.ZERO);
            return toStatus(budget, spent.setScale(2, RoundingMode.UNNECESSARY));
        }).toList();
    }

    @Transactional
    public BudgetResponse create(Long userId, BudgetCreateRequest request) {
        Category category = request.categoryId() == null ? null : expenseCategories.resolve(userId,
                request.categoryId(), null, BudgetErrorCode.BUDGET_CATEGORY_NOT_EXPENSE);
        if (budgetRepository.existsFor(userId, request.period().atDay(1), request.categoryId())) {
            throw new ConflictException(BudgetErrorCode.BUDGET_ALREADY_EXISTS, displayName(category));
        }
        Budget budget = budgetRepository.save(Budget.create(userId, category, request.period(),
                request.limitAmount(), request.alertThresholdOrDefault()));
        return budgetMapper.toResponse(budget);
    }

    @Transactional
    public BudgetResponse update(Long userId, Long id, BudgetUpdateRequest request) {
        Budget budget = findOwned(userId, id);
        budget.update(request.limitAmount(), request.alertThresholdOrDefault());
        return budgetMapper.toResponse(budget);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        budgetRepository.delete(findOwned(userId, id));
    }

    /**
     * Kaynak ayın bütçelerini hedef aya kopyalar. Hedefte aynı kategori (ya da toplam) için bütçe varsa o
     * atlanır, üzerine yazılmaz: kullanıcının bu ay için ayarladığı limit kaybolmasın. Kategorisi sonradan
     * pasifleşmiş bütçe de atlanır (pasif kategoriye yeni harcama girilemez). Tekrar çalıştırmak güvenlidir.
     *
     * @param to   boşsa içinde bulunulan ay
     * @param from boşsa hedeften bir önceki ay
     */
    @Transactional
    public BudgetCopyResponse copy(Long userId, YearMonth from, YearMonth to) {
        YearMonth target = orCurrent(to);
        YearMonth source = from != null ? from : target.minusMonths(1);
        if (source.equals(target)) {
            throw new BaseException(BudgetErrorCode.BUDGET_COPY_SAME_PERIOD);
        }

        Set<Long> existing = budgetRepository.findByPeriod(userId, target.atDay(1)).stream()
                .map(Budget::categoryKey)
                .collect(Collectors.toSet());
        int copied = 0;
        int skipped = 0;
        for (Budget budget : budgetRepository.findByPeriod(userId, source.atDay(1))) {
            boolean inactive = budget.getCategory() != null && !budget.getCategory().isActive();
            if (existing.contains(budget.categoryKey()) || inactive) {
                skipped++;
            } else {
                budgetRepository.save(budget.copyTo(target));
                copied++;
            }
        }
        log.info("Bütçeler kopyalandı: userId={}, {} → {}, kopyalanan={}, atlanan={}", userId, source, target,
                copied, skipped);
        return new BudgetCopyResponse(copied, skipped, list(userId, target));
    }

    private BudgetStatusResponse toStatus(Budget budget, BigDecimal spent) {
        BigDecimal limit = budget.getLimitAmount();
        BigDecimal percent = spent.multiply(HUNDRED).divide(limit, 1, RoundingMode.HALF_UP);
        return new BudgetStatusResponse(budget.getId(), budgetMapper.toCategorySummary(budget.getCategory()),
                budget.getPeriodMonth(), limit, budget.getAlertThreshold(), spent, limit.subtract(spent), percent,
                level(spent, limit, budget.getAlertThreshold()));
    }

    /** Yuvarlanmış yüzdeyle değil tam değerlerle karşılaştırılır: %79,96 "80,0" görünse de eşik altıdır. */
    static Level level(BigDecimal spent, BigDecimal limit, int alertThreshold) {
        if (spent.compareTo(limit) > 0) {
            return Level.EXCEEDED;
        }
        if (spent.multiply(HUNDRED).compareTo(limit.multiply(BigDecimal.valueOf(alertThreshold))) >= 0) {
            return Level.WARNING;
        }
        return Level.NORMAL;
    }

    private YearMonth orCurrent(YearMonth period) {
        return period != null ? period : YearMonth.from(TimeConfig.today(clock));
    }

    private static String displayName(Category category) {
        return category == null ? "Toplam bütçe" : category.getName();
    }

    private Budget findOwned(Long userId, Long id) {
        return budgetRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.BUDGET_NOT_FOUND));
    }
}
