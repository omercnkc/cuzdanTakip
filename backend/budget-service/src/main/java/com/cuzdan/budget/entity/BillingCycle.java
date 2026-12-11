package com.cuzdan.budget.entity;

/** Abonelik ödeme periyodu. Sonraki tarih hesabı: {@link com.cuzdan.budget.service.BillingDates} (çapa start_date). */
public enum BillingCycle {
    WEEKLY,
    MONTHLY,
    YEARLY
}
