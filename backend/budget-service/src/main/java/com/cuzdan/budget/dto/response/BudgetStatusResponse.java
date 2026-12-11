package com.cuzdan.budget.dto.response;

import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * İlerleme çubuğu için bütçe durumu (GET /api/budgets/status).
 *
 * @param category  null = toplam bütçe (ayın tüm giderleri)
 * @param spent     o ayın giderleri (kategori bütçesinde yalnızca o kategori); tüm kaynaklar dahil
 * @param remaining limit − harcanan; aşıldıysa negatif
 * @param percent   harcanan / limit × 100, bir ondalık (aşımda 100'den büyük)
 * @param level     renk: NORMAL (eşik altı), WARNING (eşik ile limit arası), EXCEEDED (limit aşıldı)
 */
public record BudgetStatusResponse(Long id, CategorySummary category, YearMonth period, BigDecimal limitAmount,
                                   int alertThreshold, BigDecimal spent, BigDecimal remaining, BigDecimal percent,
                                   Level level) {

    public enum Level {
        NORMAL,
        WARNING,
        EXCEEDED
    }
}
