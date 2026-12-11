package com.cuzdan.budget.dto.response;

import com.cuzdan.budget.entity.BillRecurrence;
import com.cuzdan.budget.entity.BillStatus;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fatura. Ödenmemişse paidDate, paidAmount ve paidTransactionId null'dır.
 *
 * @param dueDay            MONTHLY faturada sonraki ayların son ödeme günü (ayda yoksa ayın son günü)
 * @param paidTransactionId ödeme ile oluşan gider kaydı (source = BILL); işlemler ekranına bağlantı için
 */
public record BillResponse(Long id, String name, CategorySummary category, BigDecimal amount, LocalDate dueDate,
                           int dueDay, BillStatus status, BillRecurrence recurrence, LocalDate paidDate,
                           BigDecimal paidAmount, Long paidTransactionId) {
}
