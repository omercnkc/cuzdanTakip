package com.cuzdan.budget.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Durum türetme, ödeme ve sonraki ayın faturası (DB'siz). */
class BillTest {

    private static final LocalDate TODAY = LocalDate.parse("2026-12-11");
    private final Category category = Category.createForUser(7L, "Elektrik", TransactionType.EXPENSE, "bi-plug", "#EAB308");

    private Bill bill(String dueDate) {
        return Bill.create(7L, category, " Elektrik ", new BigDecimal("845.5"), LocalDate.parse(dueDate),
                BillRecurrence.MONTHLY, TODAY);
    }

    @ParameterizedTest(name = "son ödeme {0} → {1}")
    @CsvSource({
            "2026-12-20, PENDING",
            "2026-12-11, PENDING",   // son gün bugün: henüz gecikmedi
            "2026-12-10, OVERDUE",
            "2025-01-01, OVERDUE"
    })
    void odenmemisFaturaninDurumuSonOdemeTarihindenTuretilir(String dueDate, BillStatus expected) {
        assertThat(bill(dueDate).getStatus()).isEqualTo(expected);
    }

    @Test
    void olusturmaAlanlari() {
        Bill bill = bill("2026-12-31");

        assertThat(bill.getName()).isEqualTo("Elektrik");
        assertThat(bill.getAmount()).hasToString("845.50");
        assertThat(bill.getDueDay()).isEqualTo(31);
        assertThat(bill.isPaid()).isFalse();
        assertThat(bill.getPaidDate()).isNull();
    }

    @Test
    void guncellemeDurumuVeCapaGunuYenidenHesaplar() {
        Bill bill = bill("2026-12-05");
        assertThat(bill.getStatus()).isEqualTo(BillStatus.OVERDUE);

        bill.update(category, "Elektrik", new BigDecimal("900"), LocalDate.parse("2026-12-15"), BillRecurrence.MONTHLY,
                TODAY);

        assertThat(bill.getStatus()).isEqualTo(BillStatus.PENDING);
        assertThat(bill.getDueDay()).isEqualTo(15);
        assertThat(bill.getAmount()).hasToString("900.00");
    }

    @Test
    void odeme() {
        Bill bill = bill("2026-12-20");

        bill.pay(new BigDecimal("850"), TODAY, 99L);

        assertThat(bill.isPaid()).isTrue();
        assertThat(bill.getStatus()).isEqualTo(BillStatus.PAID);
        assertThat(bill.getPaidAmount()).hasToString("850.00");
        assertThat(bill.getPaidDate()).isEqualTo(TODAY);
        assertThat(bill.getPaidTransactionId()).isEqualTo(99L);
        assertThat(bill.getAmount()).hasToString("845.50");   // fatura tutarı değişmez
    }

    @Test
    void sonrakiAylarCapaGunuyleKaymadanAcilir() {
        // 31 Oca → 28 Şub → 31 Mar → 30 Nis → 31 May (her fatura bir öncekinden üretilir)
        Bill bill = Bill.create(7L, category, "Kart", new BigDecimal("100"), LocalDate.parse("2027-01-31"),
                BillRecurrence.MONTHLY, TODAY);
        StringBuilder chain = new StringBuilder(bill.getDueDate().toString());
        for (int i = 0; i < 4; i++) {
            bill = bill.nextMonth(TODAY);
            chain.append(" → ").append(bill.getDueDate());
        }
        assertThat(chain).hasToString("2027-01-31 → 2027-02-28 → 2027-03-31 → 2027-04-30 → 2027-05-31");
        assertThat(bill.getDueDay()).isEqualTo(31);
    }

    @Test
    void artikYildaSubat29() {
        Bill bill = Bill.create(7L, category, "Kart", new BigDecimal("100"), LocalDate.parse("2028-01-30"),
                BillRecurrence.MONTHLY, TODAY);

        assertThat(bill.nextMonth(TODAY).getDueDate()).isEqualTo("2028-02-29");
        assertThat(bill.nextMonth(TODAY).nextMonth(TODAY).getDueDate()).isEqualTo("2028-03-30");
    }

    @Test
    void sonrakiAyinFaturasiOdenmemisVeAyniBilgilerle() {
        Bill bill = bill("2026-12-20");
        bill.pay(new BigDecimal("850"), TODAY, 99L);

        Bill next = bill.nextMonth(TODAY);

        assertThat(next.getStatus()).isEqualTo(BillStatus.PENDING);
        assertThat(next.getDueDate()).isEqualTo("2027-01-20");
        assertThat(next.getAmount()).hasToString("845.50");
        assertThat(next.getName()).isEqualTo("Elektrik");
        assertThat(next.getCategory()).isSameAs(category);
        assertThat(next.getRecurrence()).isEqualTo(BillRecurrence.MONTHLY);
        assertThat(next.getPaidDate()).isNull();
        assertThat(next.getPaidAmount()).isNull();
        assertThat(next.getPaidTransactionId()).isNull();
        assertThat(next.getUserId()).isEqualTo(7L);
    }

    @Test
    void cokGecOdenenFaturaninSonrakiAyiDogrudanGecikmisAcilir() {
        // Ekim faturası Aralık'ta ödendi: Kasım'ın son günü de geçmiş
        Bill october = bill("2026-10-15");

        assertThat(october.nextMonth(TODAY).getStatus()).isEqualTo(BillStatus.OVERDUE);
    }

    @ParameterizedTest(name = "{0} ayında gün {1} → {2}")
    @CsvSource({
            "2027-02, 31, 2027-02-28",
            "2028-02, 31, 2028-02-29",
            "2027-04, 31, 2027-04-30",
            "2027-04, 15, 2027-04-15",
            "2027-03, 31, 2027-03-31"
    })
    void ayinSonGunuSikistirmasi(String month, int day, LocalDate expected) {
        assertThat(Bill.dueDateIn(YearMonth.parse(month), day)).isEqualTo(expected);
    }
}
