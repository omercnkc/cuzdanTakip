package com.cuzdan.budget.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fatura son ödeme gününü ödenmeden geçirdi, durumu OVERDUE oldu (plan §5.2 A16, routing key: bill.overdue).
 * Fatura başına bir kez: job yalnızca PENDING faturaları işler.
 */
public record BillOverdueEvent(Long userId, Long billId, String name, BigDecimal amount, LocalDate dueDate)
        implements IntegrationEvent {

    public static final String EVENT_TYPE = "bill.overdue";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
