package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_DUPLICATE_PARTICIPANT;
import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_INVALID_AMOUNT;
import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_INVALID_SHARE;
import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_NO_PARTICIPANTS;
import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_PERCENT_SUM_MISMATCH;
import static com.cuzdan.group.exception.GroupErrorCode.SPLIT_SUM_MISMATCH;

import com.cuzdan.common.exception.BusinessException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Ortak harcamayı kişi başı paylara böler (plan §7.3). Saf hesap: Spring, veritabanı ya da saat kullanmaz; aynı
 * girdi her zaman aynı sonucu verir. Bu yüzden durumsuz bir yardımcı sınıftır ve doğrudan birim testlenir.
 *
 * <h2>Değişmezler (her yöntem için)</h2>
 * <ul>
 *   <li>Payların toplamı <b>tam olarak</b> tutara eşittir (kuruş kaybolmaz, fazladan kuruş doğmaz).</li>
 *   <li>Her pay ≥ 0 ve 2 ondalıklıdır; sonuç girdi sırasındadır.</li>
 *   <li>Yuvarlamada artan kuruşlar ödeyen kişinin payına eklenir; ödeyen paylaşanlar arasında değilse listedeki
 *       ilk kişiye (plan: 100 ₺ / 3 = 33,33 + 33,33 + 33,34).</li>
 * </ul>
 * Kuruşlar hiçbir zaman double ile hesaplanmaz: 0,1 + 0,2 double'da 0,30000000000000004'tür.
 */
public final class SplitCalculator {

    static final int SCALE = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private SplitCalculator() {
    }

    /** Hesaplanan pay. {@code percent} yalnızca PERCENTAGE bölüştürmede dolu. */
    public record Share(Long userId, BigDecimal amount, BigDecimal percent) {
    }

    /** EXACT için tutar, PERCENTAGE için yüzde. */
    public record Portion(Long userId, BigDecimal value) {
    }

    /**
     * EQUAL: tutar katılımcılara eşit bölünür. Taban pay aşağı yuvarlanır, kalan kuruşlar (en fazla n−1) ödeyene.
     * 1000 ₺ / 7 = 142,85 × 7 = 999,95 → kalan 0,05 ödeyene: 142,90.
     */
    public static List<Share> equal(BigDecimal amount, List<Long> participantIds, Long payerId) {
        requireValidAmount(amount);
        requireParticipants(participantIds);
        BigDecimal count = BigDecimal.valueOf(participantIds.size());
        BigDecimal base = amount.divide(count, SCALE, RoundingMode.DOWN);
        BigDecimal remainder = amount.subtract(base.multiply(count));

        int receiver = remainderReceiver(participantIds, payerId);
        List<Share> shares = new ArrayList<>(participantIds.size());
        for (int i = 0; i < participantIds.size(); i++) {
            BigDecimal share = i == receiver ? base.add(remainder) : base;
            shares.add(new Share(participantIds.get(i), share.setScale(SCALE), null));
        }
        return shares;
    }

    /** EXACT: paylar olduğu gibi alınır; toplamları tutara eşit olmalı (yuvarlama yok). */
    public static List<Share> exact(BigDecimal amount, List<Portion> portions) {
        requireValidAmount(amount);
        requireParticipants(portions.stream().map(Portion::userId).toList());
        BigDecimal sum = BigDecimal.ZERO;
        List<Share> shares = new ArrayList<>(portions.size());
        for (Portion portion : portions) {
            BigDecimal value = requireMoney(portion.value());
            sum = sum.add(value);
            shares.add(new Share(portion.userId(), value.setScale(SCALE), null));
        }
        if (sum.compareTo(amount) != 0) {
            throw new BusinessException(SPLIT_SUM_MISMATCH, sum, amount);
        }
        return shares;
    }

    /**
     * PERCENTAGE: yüzdeler toplamı 100 olmalı. Her pay tutar × yüzde / 100, aşağı yuvarlanır; kalan kuruşlar
     * ödeyene. 10 ₺ için %33,33 / %33,33 / %33,34 → 3,33 + 3,33 + 3,33 = 9,99, kalan 0,01 ödeyene.
     */
    public static List<Share> percentage(BigDecimal amount, List<Portion> portions, Long payerId) {
        requireValidAmount(amount);
        List<Long> userIds = portions.stream().map(Portion::userId).toList();
        requireParticipants(userIds);
        BigDecimal percentSum = BigDecimal.ZERO;
        for (Portion portion : portions) {
            percentSum = percentSum.add(requirePercent(portion.value()));
        }
        if (percentSum.compareTo(HUNDRED) != 0) {
            throw new BusinessException(SPLIT_PERCENT_SUM_MISMATCH, percentSum);
        }

        List<BigDecimal> amounts = new ArrayList<>(portions.size());
        BigDecimal allocated = BigDecimal.ZERO;
        for (Portion portion : portions) {
            BigDecimal share = amount.multiply(portion.value()).divide(HUNDRED, SCALE, RoundingMode.DOWN);
            amounts.add(share);
            allocated = allocated.add(share);
        }
        int receiver = remainderReceiver(userIds, payerId);
        amounts.set(receiver, amounts.get(receiver).add(amount.subtract(allocated)));

        List<Share> shares = new ArrayList<>(portions.size());
        for (int i = 0; i < portions.size(); i++) {
            Portion portion = portions.get(i);
            shares.add(new Share(portion.userId(), amounts.get(i).setScale(SCALE),
                    portion.value().setScale(SCALE)));
        }
        return shares;
    }

    // ---------- doğrulama ----------

    /** Artan kuruşu alacak kişinin sırası: ödeyen paylaşanlar arasındaysa o, değilse ilk kişi. */
    private static int remainderReceiver(List<Long> userIds, Long payerId) {
        int payerIndex = userIds.indexOf(payerId);
        return payerIndex >= 0 ? payerIndex : 0;
    }

    private static void requireValidAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || decimals(amount) > SCALE) {
            throw new BusinessException(SPLIT_INVALID_AMOUNT);
        }
    }

    private static void requireParticipants(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            throw new BusinessException(SPLIT_NO_PARTICIPANTS);
        }
        Set<Long> seen = new HashSet<>();
        for (Long userId : userIds) {
            if (userId == null || !seen.add(userId)) {
                throw new BusinessException(SPLIT_DUPLICATE_PARTICIPANT);
            }
        }
    }

    /** Pay tutarı: 0 olabilir (ör. bir kişi hiç pay almıyor), negatif ya da kuruştan küçük olamaz. */
    private static BigDecimal requireMoney(BigDecimal value) {
        if (value == null || value.signum() < 0 || decimals(value) > SCALE) {
            throw new BusinessException(SPLIT_INVALID_SHARE, value);
        }
        return value;
    }

    /** Yüzde: 0–100, en fazla 2 ondalık (şemadaki DECIMAL(5,2) ve CHECK ile aynı sınır). */
    private static BigDecimal requirePercent(BigDecimal value) {
        if (value == null || value.signum() < 0 || value.compareTo(HUNDRED) > 0 || decimals(value) > SCALE) {
            throw new BusinessException(SPLIT_INVALID_SHARE, value);
        }
        return value;
    }

    /** "100.000" 2 ondalık sayılır, "0.001" sayılmaz: sondaki sıfırlar atılarak bakılır. */
    private static int decimals(BigDecimal value) {
        return Math.max(0, value.stripTrailingZeros().scale());
    }
}
