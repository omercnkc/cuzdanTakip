package com.cuzdan.budget.dto.response;

/**
 * POST /api/bills/{id}/pay sonucu.
 *
 * @param bill          ödenmiş fatura (PAID)
 * @param transactionId oluşan gider kaydı
 * @param nextBill      MONTHLY ise açılan sonraki ayın faturası, değilse null
 */
public record BillPayResponse(BillResponse bill, Long transactionId, BillResponse nextBill) {
}
