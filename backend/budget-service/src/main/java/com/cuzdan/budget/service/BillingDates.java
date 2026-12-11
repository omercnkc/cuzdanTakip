package com.cuzdan.budget.service;

import com.cuzdan.budget.entity.BillingCycle;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Objects;

/**
 * Abonelik ödeme tarihleri. Her dönem tarihi çapadan ({@code start_date}) hesaplanır, bir önceki dönemden değil:
 * {@code next.plusMonths(1)} zinciri 31 Oca → 28 Şub → 28 Mar diye kalıcı olarak kayardı;
 * {@code start.plusMonths(n)} ise 31 Oca → 28 Şub → 31 Mar verir (geçersiz gün ayın son gününe sıkıştırılır).
 *
 * <p>Saf fonksiyonlar: "bugün" bilgisi içeride yoktur, çağıran {@link java.time.Clock}'tan alıp verir.
 */
public final class BillingDates {

    private BillingDates() {
    }

    /** {@code n}'inci dönemin tarihi; {@code n = 0} başlangıç tarihidir. */
    public static LocalDate billingDate(LocalDate start, BillingCycle cycle, long n) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(cycle, "cycle");
        if (n < 0) {
            throw new IllegalArgumentException("Dönem numarası negatif olamaz: " + n);
        }
        return switch (cycle) {
            case WEEKLY -> start.plusWeeks(n);
            case MONTHLY -> start.plusMonths(n);
            case YEARLY -> start.plusYears(n);
        };
    }

    /**
     * {@code date}'ten kesin sonraki ilk dönem tarihi. {@code date} başlangıçtan önceyse başlangıç tarihi döner.
     * Job bir dönemi ücretlendirdikten sonra {@code next_billing_date}'i bununla ileri alır.
     */
    public static LocalDate nextBillingDateAfter(LocalDate start, BillingCycle cycle, LocalDate date) {
        Objects.requireNonNull(date, "date");
        // Yaklaşık dönem sayısı O(1) bulunur (yıllarca kapalı kalan abonelikte tek tek saymamak için).
        // between ay sonunda eksik sayabilir (31 Oca → 28 Şub = 0 ay), bu yüzden bir eksiğinden başlanıp ileri gidilir.
        long n = Math.max(0, periodsBetween(start, cycle, date) - 1);
        LocalDate candidate = billingDate(start, cycle, n);
        while (!candidate.isAfter(date)) {
            candidate = billingDate(start, cycle, ++n);
        }
        return candidate;
    }

    /** {@code date} bir dönem günüyse kendisi, değilse sonraki dönem tarihi (oluşturma ve "devam et" için). */
    public static LocalDate firstBillingDateOnOrAfter(LocalDate start, BillingCycle cycle, LocalDate date) {
        Objects.requireNonNull(date, "date");
        return nextBillingDateAfter(start, cycle, date.minusDays(1));
    }

    private static long periodsBetween(LocalDate start, BillingCycle cycle, LocalDate date) {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(cycle, "cycle");
        ChronoUnit unit = switch (cycle) {
            case WEEKLY -> ChronoUnit.WEEKS;
            case MONTHLY -> ChronoUnit.MONTHS;
            case YEARLY -> ChronoUnit.YEARS;
        };
        return unit.between(start, date);
    }
}
