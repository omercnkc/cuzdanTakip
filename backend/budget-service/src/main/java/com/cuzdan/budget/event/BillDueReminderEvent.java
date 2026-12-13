package com.cuzdan.budget.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Ödenmemiş faturanın son günü yaklaşıyor (plan §5.2 A16, routing key: bill.due.reminder): 3 gün kala ve son
 * gün. Bildirim: "Elektrik faturasının son ödeme günü 3 gün sonra (845,50 TL)" / "... bugün".
 */
public record BillDueReminderEvent(Long userId, Long billId, String name, BigDecimal amount, LocalDate dueDate,
                                   int daysLeft) implements IntegrationEvent {

    public static final String EVENT_TYPE = "bill.due.reminder";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
