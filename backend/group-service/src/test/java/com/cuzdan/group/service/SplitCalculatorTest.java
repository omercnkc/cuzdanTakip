package com.cuzdan.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.group.exception.GroupErrorCode;
import com.cuzdan.group.service.SplitCalculator.Portion;
import com.cuzdan.group.service.SplitCalculator.Share;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.LongStream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** SplitCalculator: plan §7.3 kuruş yuvarlama kuralı ve "toplam her zaman tutara eşit" değişmezi. */
class SplitCalculatorTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long OUTSIDER = 99L;

    @Nested
    class Equal {

        @Test
        void yuzLiraUcKisi_artanKurusOdeyene() {
            // Plan örneği: 33,33 + 33,33 + 33,34; ödeyen B (ortada)
            assertThat(amounts(SplitCalculator.equal(money("100.00"), List.of(A, B, C), B)))
                    .containsExactly("33.33", "33.34", "33.33");
        }

        @Test
        void odeyenPaylasanlarArasindaDegilseIlkKisiye() {
            assertThat(amounts(SplitCalculator.equal(money("100.00"), List.of(A, B, C), OUTSIDER)))
                    .containsExactly("33.34", "33.33", "33.33");
        }

        /** tutar, kişi sayısı, ödeyenin payı, diğerlerinin payı (ödeyen listede ilk kişi). */
        @ParameterizedTest(name = "{0} ₺ / {1} kişi → ödeyen {2}, diğerleri {3}")
        @CsvSource({
                "90.00,   3, 30.00,  30.00",   // tam bölünür, kalan yok
                "1000.00, 7, 142.90, 142.85",  // 142,85 × 7 = 999,95 → kalan 0,05
                "0.01,    3, 0.01,   0.00",    // bir kuruş: yalnızca ödeyene, diğer paylar 0
                "0.05,    6, 0.05,   0.00",    // kişi başı taban 0 kuruş
                "10,      4, 2.50,   2.50",    // ondalıksız girilen tutar da 2 ondalıkla döner
                "250.00,  1, 250.00, 250.00",  // tek kişi tamamını öder
        })
        void ornekler(String amount, int people, String payerShare, String othersShare) {
            List<Long> ids = LongStream.rangeClosed(1, people).boxed().toList();
            List<Share> shares = SplitCalculator.equal(money(amount), ids, 1L);

            assertThat(shares.getFirst().amount()).isEqualByComparingTo(payerShare);
            assertThat(shares.getFirst().amount().scale()).isEqualTo(2);
            shares.stream().skip(1).forEach(s -> assertThat(s.amount()).isEqualByComparingTo(othersShare));
            assertThat(sum(shares)).isEqualByComparingTo(amount);
        }

        @Test
        void sonucGirdiSirasindaVeYuzdeBos() {
            List<Share> shares = SplitCalculator.equal(money("30"), List.of(C, A, B), A);

            assertThat(shares).extracting(Share::userId).containsExactly(C, A, B);
            assertThat(shares).extracting(Share::percent).containsOnlyNulls();
        }

        /**
         * Özellik tabanlı (property-based) kontrol: 10.000 rastgele tutar ve kişi sayısında değişmezler. Sabit tohum
         * (seed): test her çalıştırmada aynı sayılarla koşar, bir hata çıkarsa tekrar üretilebilir.
         */
        @Test
        void rastgeleGirdilerdeToplamHepTutaraEsit_farkEnFazlaNEksiBirKurus() {
            Random random = new Random(42);
            for (int i = 0; i < 10_000; i++) {
                BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(1_000_000), 2); // 0,01 – 10.000,00
                int people = 1 + random.nextInt(12);
                List<Long> ids = LongStream.rangeClosed(1, people).boxed().toList();
                long payer = 1 + random.nextInt(people + 1); // bazen paylaşanlar dışında

                List<Share> shares = SplitCalculator.equal(amount, ids, payer);

                assertThat(sum(shares)).as("%s / %d", amount, people).isEqualByComparingTo(amount);
                BigDecimal min = shares.stream().map(Share::amount).min(BigDecimal::compareTo).orElseThrow();
                BigDecimal max = shares.stream().map(Share::amount).max(BigDecimal::compareTo).orElseThrow();
                assertThat(min.signum()).isGreaterThanOrEqualTo(0);
                assertThat(max.subtract(min)).isLessThanOrEqualTo(BigDecimal.valueOf(people - 1, 2));
            }
        }
    }

    @Nested
    class Exact {

        @Test
        void planOrnegi_1200() {
            List<Share> shares = SplitCalculator.exact(money("1200.00"),
                    List.of(portion(A, "500.00"), portion(B, "400.00"), portion(C, "300")));

            assertThat(amounts(shares)).containsExactly("500.00", "400.00", "300.00");
        }

        @Test
        void sifirPayOlabilir() {
            assertThat(amounts(SplitCalculator.exact(money("50"), List.of(portion(A, "50"), portion(B, "0")))))
                    .containsExactly("50.00", "0.00");
        }

        @Test
        void toplamTutmazsaTurkceBicimliMesaj() {
            assertError(() -> SplitCalculator.exact(money("1200.00"),
                            List.of(portion(A, "500.00"), portion(B, "400.00"), portion(C, "299.99"))),
                    GroupErrorCode.SPLIT_SUM_MISMATCH,
                    "Payların toplamı (1.199,99) harcama tutarına (1.200) eşit değil");
        }

        @ParameterizedTest
        @ValueSource(strings = {"-1.00", "10.001"})
        void negatifYaDaKurustanKucukPayReddedilir(String bad) {
            assertError(() -> SplitCalculator.exact(money("10"), List.of(portion(A, bad))),
                    GroupErrorCode.SPLIT_INVALID_SHARE, null);
        }
    }

    @Nested
    class Percentage {

        @Test
        void yuzLiraUcteBir_kalanYok() {
            List<Share> shares = SplitCalculator.percentage(money("100.00"),
                    List.of(portion(A, "33.33"), portion(B, "33.33"), portion(C, "33.34")), A);

            assertThat(amounts(shares)).containsExactly("33.33", "33.33", "33.34");
            assertThat(shares).extracting(s -> s.percent().toPlainString()).containsExactly("33.33", "33.33", "33.34");
        }

        @Test
        void onLiraUcteBir_kalanKurusOdeyene() {
            // 3,333 → 3,33; 3,333 → 3,33; 3,334 → 3,33; toplam 9,99 → kalan 0,01 ödeyen C'ye
            List<Share> shares = SplitCalculator.percentage(money("10.00"),
                    List.of(portion(A, "33.33"), portion(B, "33.33"), portion(C, "33.34")), C);

            assertThat(amounts(shares)).containsExactly("3.33", "3.33", "3.34");
        }

        @Test
        void sifirYuzdeVeTekKisiYuzde100() {
            assertThat(amounts(SplitCalculator.percentage(money("80"),
                    List.of(portion(A, "100"), portion(B, "0")), B))).containsExactly("80.00", "0.00");
        }

        @Test
        void rastgeleYuzdelerdeToplamHepTutaraEsit() {
            Random random = new Random(7);
            for (int i = 0; i < 5_000; i++) {
                BigDecimal amount = BigDecimal.valueOf(1 + random.nextInt(1_000_000), 2);
                int people = 1 + random.nextInt(8);
                List<Portion> portions = randomPercents(random, people);

                List<Share> shares = SplitCalculator.percentage(amount, portions, 1L);

                assertThat(sum(shares)).isEqualByComparingTo(amount);
                assertThat(shares).allSatisfy(s -> assertThat(s.amount().signum()).isGreaterThanOrEqualTo(0));
            }
        }

        @Test
        void yuzdelerToplami100Degilse() {
            assertError(() -> SplitCalculator.percentage(money("100"),
                            List.of(portion(A, "33.33"), portion(B, "33.33"), portion(C, "33.33")), A),
                    GroupErrorCode.SPLIT_PERCENT_SUM_MISMATCH, "Yüzdelerin toplamı 100 olmalı (şu an: 99,99)");
        }

        @ParameterizedTest
        @ValueSource(strings = {"-5", "100.01", "12.345"})
        void aralikDisiYaDaUcOndalikliYuzde(String bad) {
            assertError(() -> SplitCalculator.percentage(money("100"), List.of(portion(A, bad)), A),
                    GroupErrorCode.SPLIT_INVALID_SHARE, null);
        }

        /** Toplamı tam 100 olan rastgele yüzdeler (2 ondalık): 10.000'i (yüzbinde birlik) parçalara böler. */
        private List<Portion> randomPercents(Random random, int people) {
            List<Portion> portions = new ArrayList<>();
            int remaining = 10_000;
            for (int p = 1; p < people; p++) {
                int part = random.nextInt(remaining + 1);
                portions.add(new Portion((long) p, BigDecimal.valueOf(part, 2)));
                remaining -= part;
            }
            portions.add(new Portion((long) people, BigDecimal.valueOf(remaining, 2)));
            return portions;
        }
    }

    @Nested
    class OrtakDogrulama {

        @ParameterizedTest
        @ValueSource(strings = {"0", "-10", "10.005"})
        void gecersizTutar(String bad) {
            assertError(() -> SplitCalculator.equal(money(bad), List.of(A), A), GroupErrorCode.SPLIT_INVALID_AMOUNT,
                    "Tutar 0'dan büyük ve en fazla 2 ondalık basamaklı olmalı");
        }

        @Test
        void sondakiSifirlarOndalikSayilmaz() {
            assertThat(amounts(SplitCalculator.equal(money("100.000"), List.of(A, B), A)))
                    .containsExactly("50.00", "50.00");
        }

        @Test
        void bosListeVeTekrarlananKisi() {
            assertError(() -> SplitCalculator.equal(money("10"), List.of(), A), GroupErrorCode.SPLIT_NO_PARTICIPANTS,
                    null);
            assertError(() -> SplitCalculator.equal(money("10"), List.of(A, B, A), A),
                    GroupErrorCode.SPLIT_DUPLICATE_PARTICIPANT, null);
            assertError(() -> SplitCalculator.exact(money("10"), List.of(portion(A, "5"), portion(A, "5"))),
                    GroupErrorCode.SPLIT_DUPLICATE_PARTICIPANT, null);
        }
    }

    // ---------- yardımcılar ----------

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    private static Portion portion(long userId, String value) {
        return new Portion(userId, new BigDecimal(value));
    }

    private static List<String> amounts(List<Share> shares) {
        return shares.stream().map(s -> s.amount().toPlainString()).toList();
    }

    private static BigDecimal sum(List<Share> shares) {
        return shares.stream().map(Share::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static void assertError(ThrowingCallable call, GroupErrorCode code, String message) {
        var assertion = assertThatThrownBy(call)
                .isInstanceOf(BaseException.class)
                .satisfies(e -> assertThat(((BaseException) e).getErrorCode()).isEqualTo(code));
        if (message != null) {
            assertion.hasMessage(message);
        }
    }
}
