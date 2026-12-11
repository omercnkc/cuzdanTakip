package com.cuzdan.budget.service;

import static com.cuzdan.budget.entity.BillingCycle.MONTHLY;
import static com.cuzdan.budget.entity.BillingCycle.YEARLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.budget.entity.BillingCycle;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

class BillingDatesTest {

    private static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    // --- billingDate: n'inci dönem çapadan hesaplanır ---

    @ParameterizedTest(name = "{0} {1} + {2} dönem = {3}")
    @CsvSource({
            // Ay sonu: 31 Ocak → 28 Şubat → yine 31 Mart (kayma yok)
            "2026-01-31, MONTHLY, 0, 2026-01-31",
            "2026-01-31, MONTHLY, 1, 2026-02-28",
            "2026-01-31, MONTHLY, 2, 2026-03-31",
            "2026-01-31, MONTHLY, 3, 2026-04-30",
            "2026-01-31, MONTHLY, 4, 2026-05-31",
            "2026-01-31, MONTHLY, 12, 2027-01-31",
            // Artık yıl: 29 Şubat
            "2028-01-31, MONTHLY, 1, 2028-02-29",
            "2028-01-29, MONTHLY, 1, 2028-02-29",
            "2027-01-29, MONTHLY, 1, 2027-02-28",
            "2026-01-30, MONTHLY, 1, 2026-02-28",
            "2026-01-30, MONTHLY, 2, 2026-03-30",
            // 31 Mart → 30 Nisan → 31 Mayıs
            "2026-03-31, MONTHLY, 1, 2026-04-30",
            "2026-03-31, MONTHLY, 2, 2026-05-31",
            // Haftalık: yıl ve ay geçişi
            "2026-12-29, WEEKLY, 1, 2027-01-05",
            "2026-02-26, WEEKLY, 1, 2026-03-05",
            "2028-02-26, WEEKLY, 1, 2028-03-04",
            // Yıllık 29 Şubat: artık olmayan yılda 28, sonraki artık yılda yine 29
            "2028-02-29, YEARLY, 1, 2029-02-28",
            "2028-02-29, YEARLY, 3, 2031-02-28",
            "2028-02-29, YEARLY, 4, 2032-02-29",
            "2026-06-15, YEARLY, 1, 2027-06-15"
    })
    void donemTarihiCapadanHesaplanir(LocalDate start, BillingCycle cycle, long n, LocalDate expected) {
        assertThat(BillingDates.billingDate(start, cycle, n)).isEqualTo(expected);
    }

    // --- nextBillingDateAfter: verilen tarihten kesin sonraki dönem ---

    @ParameterizedTest(name = "{0} {1}, {2} sonrası = {3}")
    @CsvSource({
            // Kayma regresyonu: 28 Şubat'tan sonra 28 Mart değil 31 Mart
            "2026-01-31, MONTHLY, 2026-01-31, 2026-02-28",
            "2026-01-31, MONTHLY, 2026-02-28, 2026-03-31",
            "2026-01-31, MONTHLY, 2026-03-01, 2026-03-31",
            "2026-01-31, MONTHLY, 2026-03-31, 2026-04-30",
            "2028-01-31, MONTHLY, 2028-02-28, 2028-02-29",
            "2028-01-31, MONTHLY, 2028-02-29, 2028-03-31",
            // Başlangıçtan önce → ilk ödeme başlangıç günüdür
            "2026-01-31, MONTHLY, 2026-01-15, 2026-01-31",
            "2026-01-31, MONTHLY, 2025-06-01, 2026-01-31",
            "2026-01-31, WEEKLY, 2026-01-30, 2026-01-31",
            // Uzun telafi: yıllar sonra da ay sonu korunur
            "2020-01-31, MONTHLY, 2026-12-15, 2026-12-31",
            "2020-01-31, MONTHLY, 2026-02-28, 2026-03-31",
            "2020-02-29, YEARLY, 2027-03-01, 2028-02-29",
            "2020-02-29, YEARLY, 2028-02-28, 2028-02-29",
            "2020-01-01, WEEKLY, 2026-12-11, 2026-12-16",
            // Ödeme günü kendisi verilirse bir sonraki
            "2026-01-05, WEEKLY, 2026-01-12, 2026-01-19",
            "2026-06-15, YEARLY, 2026-06-15, 2027-06-15"
    })
    void sonrakiDonemKesinSonradir(LocalDate start, BillingCycle cycle, LocalDate date, LocalDate expected) {
        assertThat(BillingDates.nextBillingDateAfter(start, cycle, date)).isEqualTo(expected);
    }

    @Test
    void telafiDongusuHicbirDonemiAtlamaz() {
        // 3.8 SubscriptionChargeJob'un kullanacağı döngü: next <= bugün oldukça ücretlendir ve ileri al
        LocalDate start = d("2026-01-31");
        LocalDate today = d("2026-06-10");

        var charged = new java.util.ArrayList<LocalDate>();
        LocalDate next = start;
        while (!next.isAfter(today)) {
            charged.add(next);
            next = BillingDates.nextBillingDateAfter(start, MONTHLY, next);
        }

        assertThat(charged).containsExactly(
                d("2026-01-31"), d("2026-02-28"), d("2026-03-31"), d("2026-04-30"), d("2026-05-31"));
        assertThat(next).isEqualTo(d("2026-06-30"));
    }

    // --- firstBillingDateOnOrAfter: dönem günü ise kendisi ---

    @ParameterizedTest(name = "{0} {1}, {2} ve sonrası = {3}")
    @CsvSource({
            "2026-01-31, MONTHLY, 2026-02-28, 2026-02-28",
            "2026-01-31, MONTHLY, 2026-03-01, 2026-03-31",
            "2026-01-31, MONTHLY, 2026-01-01, 2026-01-31",
            "2026-01-31, MONTHLY, 2026-01-31, 2026-01-31",
            "2026-01-05, WEEKLY, 2026-01-12, 2026-01-12",
            "2026-01-05, WEEKLY, 2026-01-13, 2026-01-19",
            "2028-02-29, YEARLY, 2029-02-28, 2029-02-28",
            "2028-02-29, YEARLY, 2029-03-01, 2030-02-28"
    })
    void ayniGunVeyaSonrakiDonem(LocalDate start, BillingCycle cycle, LocalDate date, LocalDate expected) {
        assertThat(BillingDates.firstBillingDateOnOrAfter(start, cycle, date)).isEqualTo(expected);
    }

    // --- Kaba kuvvet referansıyla karşılaştırma ---

    @ParameterizedTest
    @EnumSource(BillingCycle.class)
    void tumBaslangicVeTarihlerdeReferansIleAyni(BillingCycle cycle) {
        // 2027 (artık değil) ve 2028 (artık) boyunca her başlangıç günü × sonraki her gün
        // (yıllıkta 29 Şubat'ın iki artık yıl arasını görmek için 5 yıl)
        int years = cycle == YEARLY ? 5 : 2;
        var mismatches = new java.util.ArrayList<String>();
        for (LocalDate start = d("2027-01-01"); start.isBefore(d("2029-01-01")); start = start.plusDays(1)) {
            LocalDate end = start.plusYears(years);
            for (LocalDate date = start.minusDays(10); date.isBefore(end); date = date.plusDays(1)) {
                LocalDate actual = BillingDates.nextBillingDateAfter(start, cycle, date);
                LocalDate expected = naiveNextAfter(start, cycle, date);
                if (!actual.equals(expected)) {
                    mismatches.add("start=%s date=%s: %s != %s".formatted(start, date, actual, expected));
                }
            }
        }
        assertThat(mismatches).isEmpty();
    }

    /** Optimizasyonsuz referans: n = 0'dan tek tek say. */
    private static LocalDate naiveNextAfter(LocalDate start, BillingCycle cycle, LocalDate date) {
        long n = 0;
        while (!BillingDates.billingDate(start, cycle, n).isAfter(date)) {
            n++;
        }
        return BillingDates.billingDate(start, cycle, n);
    }

    // --- Hatalı girdi ---

    @Test
    void negatifDonemReddedilir() {
        assertThatThrownBy(() -> BillingDates.billingDate(d("2026-01-31"), MONTHLY, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nullGirdiReddedilir() {
        assertThatThrownBy(() -> BillingDates.billingDate(null, MONTHLY, 0)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> BillingDates.billingDate(d("2026-01-31"), null, 0))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> BillingDates.nextBillingDateAfter(d("2026-01-31"), YEARLY, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> BillingDates.nextBillingDateAfter(null, YEARLY, d("2026-01-31")))
                .isInstanceOf(NullPointerException.class);
    }
}
