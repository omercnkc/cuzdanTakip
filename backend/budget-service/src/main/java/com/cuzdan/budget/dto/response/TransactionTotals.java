package com.cuzdan.budget.dto.response;

import java.math.BigDecimal;

/**
 * Filtreye uyan TÜM kayıtların toplamları (yalnızca o sayfanınki değil).
 * Tip filtresi yoksa gelir ve gider ayrı verilir; tek sayıda toplamak anlamsız olurdu.
 *
 * @param net   income - expense
 * @param count filtreye uyan kayıt sayısı
 */
public record TransactionTotals(BigDecimal income, BigDecimal expense, BigDecimal net, long count) {

    public static TransactionTotals of(BigDecimal income, BigDecimal expense, long count) {
        BigDecimal safeIncome = income == null ? BigDecimal.ZERO.setScale(2) : income;
        BigDecimal safeExpense = expense == null ? BigDecimal.ZERO.setScale(2) : expense;
        return new TransactionTotals(safeIncome, safeExpense, safeIncome.subtract(safeExpense), count);
    }
}
