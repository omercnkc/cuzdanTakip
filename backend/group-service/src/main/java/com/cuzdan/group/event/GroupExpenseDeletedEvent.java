package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.util.List;

/**
 * Harcama silindi (plan §5.2 A9, routing key: group.expense.deleted). budget-service {@code source_ref_id=expenseId}
 * kayıtlarını siler; notification-service katılımcılara bildirir.
 *
 * @param participantIds silinmeden önce payı olan kullanıcılar
 */
public record GroupExpenseDeletedEvent(Long expenseId, Long groupId, String groupName, Long actorId, String actorName,
                                       String description, BigDecimal amount, List<Long> participantIds)
        implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.expense.deleted";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
