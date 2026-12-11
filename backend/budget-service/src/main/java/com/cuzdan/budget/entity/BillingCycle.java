package com.cuzdan.budget.entity;

/** Abonelik ödeme periyodu. Sonraki tarih hesabı 3.2'de (ay sonu kuralı start_date'in gününe göre). */
public enum BillingCycle {
    WEEKLY,
    MONTHLY,
    YEARLY
}
