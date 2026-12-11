package com.cuzdan.budget.service;

import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.repository.CategorySpend;
import com.cuzdan.budget.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Bir kullanıcının bir aydaki giderleri: kategori bazında ve toplam. Bütçe durumu (3.5) ve eşik kontrolü (3.6)
 * aynı hesabı kullanır; ekrandaki çubuk ile gönderilen uyarı aynı rakama bakar.
 */
record MonthlySpending(Map<Long, BigDecimal> byCategory, BigDecimal total) {

    static MonthlySpending load(TransactionRepository repository, Long userId, YearMonth month) {
        Map<Long, BigDecimal> byCategory = repository
                .sumExpensesByCategory(userId, month.atDay(1), month.atEndOfMonth()).stream()
                .collect(Collectors.toMap(CategorySpend::getCategoryId, CategorySpend::getTotal));
        BigDecimal total = byCategory.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return new MonthlySpending(byCategory, total);
    }

    /** Toplam bütçede ayın tüm giderleri, kategori bütçesinde o kategorinin giderleri; iki ondalık. */
    BigDecimal of(Budget budget) {
        BigDecimal spent = budget.getCategory() == null ? total
                : byCategory.getOrDefault(budget.getCategory().getId(), BigDecimal.ZERO);
        return spent.setScale(2);
    }
}
