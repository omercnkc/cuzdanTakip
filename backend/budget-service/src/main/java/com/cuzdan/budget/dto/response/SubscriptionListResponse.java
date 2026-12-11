package com.cuzdan.budget.dto.response;

import java.math.BigDecimal;
import java.util.List;

/**
 * GET /api/subscriptions. Toplamlar her zaman yalnızca ACTIVE aboneliklerdendir (durdurulan ve iptal edilen
 * ödeme yapmaz); status filtresi yalnızca listeyi daraltır, toplamları değiştirmez.
 *
 * @param monthlyTotal yearlyTotal / 12 (abonelik başına ayrı yuvarlamanın toplam hatası birikmesin)
 */
public record SubscriptionListResponse(List<SubscriptionResponse> items, int activeCount, BigDecimal monthlyTotal,
                                       BigDecimal yearlyTotal) {
}
