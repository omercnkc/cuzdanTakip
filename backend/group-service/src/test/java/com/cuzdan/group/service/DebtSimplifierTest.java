package com.cuzdan.group.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.group.service.DebtSimplifier.Transfer;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** DebtSimplifier: plan §7.3 örneği, uç durumlar ve rastgele girdilerde değişmezler. */
class DebtSimplifierTest {

    private static final long ALI = 1L;
    private static final long AYSE = 2L;
    private static final long MEHMET = 3L;
    private static final long ZEYNEP = 4L;

    @Test
    void planOrnegi_ikiBorcluTekAlacakli() {
        // Ayşe +225; Ali −150, Mehmet −75 → "Ali → Ayşe 150, Mehmet → Ayşe 75"
        List<Transfer> transfers = DebtSimplifier.simplify(balances(ALI, "-150", AYSE, "225", MEHMET, "-75"));

        assertThat(transfers).containsExactly(
                new Transfer(ALI, AYSE, new BigDecimal("150")),
                new Transfer(MEHMET, AYSE, new BigDecimal("75")));
    }

    @Test
    void zincirKisalir() {
        // Ali Ayşe'ye 50, Ayşe Mehmet'e 50 borçlu: net Ayşe 0 → tek ödeme Ali → Mehmet
        List<Transfer> transfers = DebtSimplifier.simplify(balances(ALI, "-50.00", AYSE, "0.00", MEHMET, "50.00"));

        assertThat(transfers).containsExactly(new Transfer(ALI, MEHMET, new BigDecimal("50.00")));
    }

    @Test
    void tekBorcluBirdenCokAlacakli_enBuyukOnce() {
        List<Transfer> transfers = DebtSimplifier.simplify(
                balances(ALI, "-100.00", AYSE, "30.00", MEHMET, "50.00", ZEYNEP, "20.00"));

        assertThat(transfers).containsExactly(
                new Transfer(ALI, MEHMET, new BigDecimal("50.00")),
                new Transfer(ALI, AYSE, new BigDecimal("30.00")),
                new Transfer(ALI, ZEYNEP, new BigDecimal("20.00")));
    }

    @Test
    void esitTutarlardaKucukKimlikOnce_sonucBelirlenimci() {
        List<Transfer> transfers = DebtSimplifier.simplify(
                balances(ZEYNEP, "-10.00", MEHMET, "-10.00", AYSE, "10.00", ALI, "10.00"));

        assertThat(transfers).containsExactly(
                new Transfer(MEHMET, ALI, new BigDecimal("10.00")),
                new Transfer(ZEYNEP, AYSE, new BigDecimal("10.00")));
    }

    @Test
    void herkesOdesmisseBosListe() {
        assertThat(DebtSimplifier.simplify(Map.of())).isEmpty();
        assertThat(DebtSimplifier.simplify(balances(ALI, "0.00", AYSE, "0"))).isEmpty();
    }

    @Test
    void toplamSifirDegilseHata() {
        assertThatThrownBy(() -> DebtSimplifier.simplify(balances(ALI, "-10.00", AYSE, "9.99")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("-0.01");
    }

    /**
     * Özellik tabanlı kontrol (sabit tohum): önerilen ödemeler uygulanınca herkesin bakiyesi tam olarak 0 olur;
     * her ödeme pozitif, borçludan alacaklıya, kimse kendine ödemez, kimse borcundan fazla ödemez; ödeme sayısı en
     * fazla (sıfır olmayan kişi − 1).
     */
    @Test
    void rastgeleBakiyelerdeOdemelerHerkesiSifirlar() {
        Random random = new Random(2026);
        for (int round = 0; round < 5_000; round++) {
            int people = 2 + random.nextInt(10);
            Map<Long, BigDecimal> balances = randomBalances(random, people);

            List<Transfer> transfers = DebtSimplifier.simplify(balances);

            Map<Long, BigDecimal> after = new HashMap<>(balances);
            for (Transfer t : transfers) {
                assertThat(t.amount().signum()).isPositive();
                assertThat(t.fromUserId()).isNotEqualTo(t.toUserId());
                assertThat(balances.get(t.fromUserId()).signum()).as("ödeyen borçlu olmalı").isNegative();
                assertThat(balances.get(t.toUserId()).signum()).as("alan alacaklı olmalı").isPositive();
                after.merge(t.fromUserId(), t.amount(), BigDecimal::add);
                after.merge(t.toUserId(), t.amount().negate(), BigDecimal::add);
            }
            assertThat(after.values()).allSatisfy(b -> assertThat(b.signum()).isZero());
            long nonZero = balances.values().stream().filter(b -> b.signum() != 0).count();
            assertThat(transfers.size()).isLessThanOrEqualTo((int) Math.max(0, nonZero - 1));
        }
    }

    /** Toplamı 0 olan rastgele kuruşlu bakiyeler: n−1 kişiye rastgele, sonuncuya kalanın tersi. */
    private static Map<Long, BigDecimal> randomBalances(Random random, int people) {
        Map<Long, BigDecimal> balances = new LinkedHashMap<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (long id = 1; id < people; id++) {
            BigDecimal balance = random.nextInt(5) == 0 ? new BigDecimal("0.00")
                    : BigDecimal.valueOf(random.nextInt(200_001) - 100_000, 2);
            balances.put(id, balance);
            sum = sum.add(balance);
        }
        balances.put((long) people, sum.negate());
        return balances;
    }

    private static Map<Long, BigDecimal> balances(Object... pairs) {
        Map<Long, BigDecimal> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((Long) pairs[i], new BigDecimal((String) pairs[i + 1]));
        }
        return map;
    }
}
