package com.cuzdan.budget.event;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Aboneliğin bir dönemi ücretlendirildi (plan §5.2 A14, routing key: subscription.charged). Job geç çalışıp
 * kaçırılan dönemleri telafi ederse her dönem için ayrı olay gider. Bildirim: "Netflix 229,99 TL gider olarak eklendi".
 *
 * @param billingDate     ödemenin düştüğü gün (gider kaydının tarihi)
 * @param transactionId   oluşan gider kaydı; abonelik "otomatik gider oluştur" kapalıysa null
 * @param nextBillingDate bu dönemden sonraki ödeme günü
 */
public record SubscriptionChargedEvent(Long userId, Long subscriptionId, String name, BigDecimal amount,
                                       String currency, LocalDate billingDate, Long transactionId,
                                       LocalDate nextBillingDate) {

    public static final String EVENT_TYPE = "subscription.charged";

    /** Gider kaydı oluştu mu; oluşmadıysa bildirim "yenilendi" der, "gider olarak eklendi" demez. */
    public boolean expenseCreated() {
        return transactionId != null;
    }
}
