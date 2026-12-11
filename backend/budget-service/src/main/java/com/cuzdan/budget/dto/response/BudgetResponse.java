package com.cuzdan.budget.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Bütçe limiti.
 *
 * @param category null = o ayın toplam bütçesi
 * @param period   "2026-12"
 */
public record BudgetResponse(Long id, CategorySummary category, YearMonth period, BigDecimal limitAmount,
                             int alertThreshold) {
}
