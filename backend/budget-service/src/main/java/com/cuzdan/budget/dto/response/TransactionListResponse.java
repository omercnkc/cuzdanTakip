package com.cuzdan.budget.dto.response;

import com.cuzdan.common.web.PageResponse;

/**
 * GET /api/transactions yanıtı.
 *
 * @param page   istenen sayfadaki kayıtlar + sayfalama bilgisi
 * @param totals filtreye uyan tüm kayıtların toplamları (sayfadan bağımsız)
 */
public record TransactionListResponse(PageResponse<TransactionResponse> page, TransactionTotals totals) {
}
