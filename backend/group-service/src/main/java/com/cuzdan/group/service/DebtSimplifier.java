package com.cuzdan.group.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Borç sadeleştirme (plan §7.3, "simplify debts"): net bakiyelerden "kim kime ne kadar ödemeli" listesi.
 * <p>
 * Algoritma (açgözlü / greedy): alacaklılar ve borçlular iki öncelik kuyruğuna ayrılır. Her adımda en büyük borçlu
 * en büyük alacaklıya {@code min(borç, alacak)} öder; sıfırlanan taraf kuyruktan çıkar, kalan tutarı olan geri
 * döner. Her adımda en az bir kişi sıfırlandığı için en fazla (n − 1) ödeme üretir (n = bakiyesi sıfır olmayan
 * kişi sayısı).
 * <p>
 * Not: "En az sayıda ödeme"nin kesin çözümü NP-zordur (bakiyeleri toplamı 0 olan en çok alt kümeye bölmek).
 * Açgözlü yöntem pratikte yeterince iyi sonuç verir ve O(n log n)'dir; Splitwise benzeri uygulamaların çoğu
 * buna benzer bir yaklaşım kullanır.
 * <p>
 * Saf hesap: aynı girdi her zaman aynı listeyi verir (eşit tutarlarda küçük kullanıcı kimliği önce).
 */
public final class DebtSimplifier {

    private DebtSimplifier() {
    }

    /** Bir ödeme önerisi: {@code fromUserId} (borçlu), {@code toUserId}'ye (alacaklı) {@code amount} öder. */
    public record Transfer(Long fromUserId, Long toUserId, BigDecimal amount) {
    }

    /** Kuyruktaki kişi; {@code amount} her zaman pozitif (borçluda borcun mutlak değeri). */
    private record Party(Long userId, BigDecimal amount) {
    }

    /** Büyük tutar önce; eşitse küçük kimlik önce (sonuç belirlenimci olsun). */
    private static final Comparator<Party> LARGEST_FIRST = Comparator
            .comparing(Party::amount, Comparator.reverseOrder())
            .thenComparing(Party::userId);

    /**
     * @param balances userId → net bakiye (pozitif alacaklı, negatif borçlu); toplamı 0 olmalı
     * @return en büyük ödemeden başlayarak öneriler; herkes 0 ise boş liste
     * @throws IllegalArgumentException bakiyelerin toplamı 0 değilse (veri tutarsız, hesap anlamsız olurdu)
     */
    public static List<Transfer> simplify(Map<Long, BigDecimal> balances) {
        BigDecimal total = balances.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() != 0) {
            throw new IllegalArgumentException("Bakiyelerin toplamı 0 olmalı, şu an: " + total);
        }
        PriorityQueue<Party> creditors = new PriorityQueue<>(LARGEST_FIRST);
        PriorityQueue<Party> debtors = new PriorityQueue<>(LARGEST_FIRST);
        balances.forEach((userId, balance) -> {
            if (balance.signum() > 0) {
                creditors.add(new Party(userId, balance));
            } else if (balance.signum() < 0) {
                debtors.add(new Party(userId, balance.negate()));
            }
        });

        List<Transfer> transfers = new ArrayList<>();
        // Toplam 0 olduğu için iki kuyruk birlikte boşalır
        while (!creditors.isEmpty() && !debtors.isEmpty()) {
            Party debtor = debtors.poll();
            Party creditor = creditors.poll();
            BigDecimal paid = debtor.amount().min(creditor.amount());
            transfers.add(new Transfer(debtor.userId(), creditor.userId(), paid));

            BigDecimal debtLeft = debtor.amount().subtract(paid);
            BigDecimal creditLeft = creditor.amount().subtract(paid);
            if (debtLeft.signum() > 0) {
                debtors.add(new Party(debtor.userId(), debtLeft));
            }
            if (creditLeft.signum() > 0) {
                creditors.add(new Party(creditor.userId(), creditLeft));
            }
        }
        return transfers;
    }
}
