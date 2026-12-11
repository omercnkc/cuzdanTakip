package com.cuzdan.budget.dto.response;

import java.util.List;

/**
 * POST /api/budgets/copy sonucu.
 *
 * @param copied  kopyalanan bütçe sayısı
 * @param skipped hedef ayda zaten olduğu ya da kategorisi pasifleştiği için kopyalanmayanlar
 * @param budgets hedef ayın tüm bütçeleri (kopyalamadan sonra)
 */
public record BudgetCopyResponse(int copied, int skipped, List<BudgetResponse> budgets) {
}
