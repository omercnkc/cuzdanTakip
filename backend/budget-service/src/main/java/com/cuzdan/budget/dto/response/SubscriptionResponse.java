package com.cuzdan.budget.dto.response;

import com.cuzdan.budget.entity.BillingCycle;
import com.cuzdan.budget.entity.SubscriptionStatus;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Abonelik kartı.
 *
 * @param monthlyCost aylığa normalize maliyet (yıllık / 12): haftalık 100 → 433,33; yıllık 1200 → 100,00.
 *                    Farklı periyotlardaki abonelikleri karşılaştırmak ve maliyet payı grafiği için
 */
public record SubscriptionResponse(Long id, String name, CategorySummary category, BigDecimal amount,
                                   String currency, BillingCycle billingCycle, LocalDate startDate,
                                   LocalDate nextBillingDate, LocalDate endDate, int reminderDaysBefore,
                                   boolean autoCreateExpense, SubscriptionStatus status, BigDecimal monthlyCost) {
}
