package com.cuzdan.budget.entity;

/** Abonelik ödeme periyodu. Sonraki tarih hesabı: {@link com.cuzdan.budget.service.BillingDates} (çapa start_date). */
public enum BillingCycle {
    /** Yılda 52 ödeme sayılır (52 hafta + 1–2 gün; maliyet karşılaştırması için yeterli yaklaşıklık). */
    WEEKLY(52),
    MONTHLY(12),
    YEARLY(1);

    private final int periodsPerYear;

    BillingCycle(int periodsPerYear) {
        this.periodsPerYear = periodsPerYear;
    }

    /** Maliyet normalizasyonu: tutar × bu sayı = yıllık maliyet. */
    public int periodsPerYear() {
        return periodsPerYear;
    }
}
