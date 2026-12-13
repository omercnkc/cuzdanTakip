package com.cuzdan.budget.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Yaklaşan abonelik ödemesi (plan §5.2 A15, routing key: subscription.reminder): ödemeden
 * {@code reminder_days_before} gün önce bir kez. Bildirim: "Spotify 3 gün sonra yenilenecek (59,99 TL)".
 */
public record SubscriptionReminderEvent(Long userId, Long subscriptionId, String name, BigDecimal amount,
                                        String currency, LocalDate billingDate, int daysLeft)
        implements IntegrationEvent {

    public static final String EVENT_TYPE = "subscription.reminder";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
