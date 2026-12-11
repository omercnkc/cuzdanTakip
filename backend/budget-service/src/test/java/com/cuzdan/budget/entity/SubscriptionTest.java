package com.cuzdan.budget.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Sonraki ödeme tarihi kuralları ve maliyet normalizasyonu (entity seviyesinde, DB'siz). */
class SubscriptionTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-11");
    private final Category category = Category.createForUser(7L, "Dijital", TransactionType.EXPENSE, "bi-tv", "#E50914");

    private Subscription create(String start, BillingCycle cycle) {
        return create(start, cycle, "100.00");
    }

    private Subscription create(String start, BillingCycle cycle, String amount) {
        return Subscription.create(7L, category, "  Netflix ", new BigDecimal(amount), cycle, LocalDate.parse(start),
                null, 3, true, TODAY);
    }

    @Test
    void yeniAbonelikAktifBaslarAdKirpilirTutarIkiHaneli() {
        Subscription s = create("2026-12-20", BillingCycle.MONTHLY, "229.9");

        assertThat(s.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(s.getName()).isEqualTo("Netflix");
        assertThat(s.getAmount()).isEqualByComparingTo("229.90").hasToString("229.90");
        assertThat(s.getCurrency()).isEqualTo("TRY");
    }

    @ParameterizedTest(name = "başlangıç {0} {1} → ilk ödeme {2}")
    @CsvSource({
            // Gelecekte başlıyorsa ilk ödeme başlangıç günü
            "2026-12-20, MONTHLY, 2026-12-20",
            // Bugün başlıyorsa bugün (job bir sonraki çalışmada işler)
            "2026-12-11, MONTHLY, 2026-12-11",
            // Geçmişte başlamışsa geçmiş dönemler gider yazılmaz: bugün ya da sonraki dönem günü
            "2026-01-31, MONTHLY, 2026-12-31",
            "2026-11-11, MONTHLY, 2026-12-11",
            "2026-10-30, MONTHLY, 2026-12-30",
            "2020-02-29, YEARLY, 2027-02-28",
            "2026-12-01, WEEKLY, 2026-12-15"
    })
    void ilkOdemeTarihi(String start, BillingCycle cycle, LocalDate expected) {
        assertThat(create(start, cycle).getNextBillingDate()).isEqualTo(expected);
    }

    @Test
    void periyotDegisirseSonrakiTarihYenidenHesaplanir() {
        Subscription s = create("2026-12-01", BillingCycle.MONTHLY);
        assertThat(s.getNextBillingDate()).isEqualTo("2027-01-01");

        s.update(category, "Netflix", new BigDecimal("100"), BillingCycle.WEEKLY, LocalDate.parse("2026-12-01"),
                null, 3, true, TODAY);

        assertThat(s.getNextBillingDate()).isEqualTo("2026-12-15");
    }

    @Test
    void baslangicDegisirseSonrakiTarihYenidenHesaplanir() {
        Subscription s = create("2026-12-01", BillingCycle.MONTHLY);

        s.update(category, "Netflix", new BigDecimal("100"), BillingCycle.MONTHLY, LocalDate.parse("2026-11-20"),
                null, 3, true, TODAY);

        assertThat(s.getNextBillingDate()).isEqualTo("2026-12-20");
    }

    @Test
    void takvimDegismezseBekleyenOdemeKorunur() {
        // Dün oluşturulmuş, ödemesi bugün; job henüz çalışmadı. Tutar güncellemesi ödemeyi atlatmamalı.
        Subscription s = Subscription.create(7L, category, "Netflix", new BigDecimal("100"), BillingCycle.MONTHLY,
                LocalDate.parse("2026-11-11"), null, 3, true, TODAY.minusDays(5));
        assertThat(s.getNextBillingDate()).isEqualTo("2026-12-11");

        s.update(category, "Netflix 4K", new BigDecimal("150"), BillingCycle.MONTHLY, LocalDate.parse("2026-11-11"),
                null, 3, true, TODAY.plusDays(1));

        assertThat(s.getNextBillingDate()).isEqualTo("2026-12-11");
        assertThat(s.getName()).isEqualTo("Netflix 4K");
    }

    @Test
    void devamEdinceDurdurulanSuredeKacanDonemlerAtlanir() {
        Subscription s = Subscription.create(7L, category, "Spor", new BigDecimal("500"), BillingCycle.MONTHLY,
                LocalDate.parse("2026-01-31"), null, 3, true, LocalDate.parse("2026-03-10"));
        assertThat(s.getNextBillingDate()).isEqualTo("2026-03-31");
        s.pause();
        assertThat(s.getStatus()).isEqualTo(SubscriptionStatus.PAUSED);

        s.resume(LocalDate.parse("2026-06-15"));

        assertThat(s.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        // Nisan ve Mayıs dönemleri ücretlendirilmez; ay sonu çapası korunur
        assertThat(s.getNextBillingDate()).isEqualTo("2026-06-30");
    }

    @Test
    void bitisTarihiKontrolu() {
        Subscription s = Subscription.create(7L, category, "Dergi", new BigDecimal("50"), BillingCycle.MONTHLY,
                LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-10"), 3, true, TODAY);

        assertThat(s.hasEndedBefore(LocalDate.parse("2026-12-10"))).isFalse();
        assertThat(s.hasEndedBefore(LocalDate.parse("2026-12-11"))).isTrue();
        assertThat(create("2026-01-01", BillingCycle.MONTHLY).hasEndedBefore(LocalDate.MAX)).isFalse();
    }

    @ParameterizedTest(name = "{1} {0} → aylık {2}, yıllık {3}")
    @CsvSource({
            "100.00, MONTHLY, 100.00, 1200.00",
            "100.00, WEEKLY, 433.33, 5200.00",
            "1199.99, YEARLY, 100.00, 1199.99",
            "229.99, MONTHLY, 229.99, 2759.88",
            "0.05, YEARLY, 0.00, 0.05"
    })
    void maliyetNormalizasyonu(String amount, BillingCycle cycle, String monthly, String yearly) {
        Subscription s = create("2026-12-20", cycle, amount);

        assertThat(s.getMonthlyCost()).hasToString(monthly);
        assertThat(s.getYearlyCost()).hasToString(yearly);
    }
}
