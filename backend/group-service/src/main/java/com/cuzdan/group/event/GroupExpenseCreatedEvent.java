package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import com.cuzdan.group.entity.ExpenseCategory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Grupta harcama eklendi (plan §5.2 A7, routing key: group.expense.created). budget-service her katılımcının payını
 * kişisel gider olarak ekler ({@code source=GROUP, source_ref_id=expenseId}); notification-service diğer üyelere
 * "X, Y TL harcama ekledi, payın Z TL" bildirimi üretir. Olay tüketicinin ihtiyacı olan her şeyi taşır: tüketici
 * group-service'e geri sormak zorunda kalmaz.
 *
 * @param actorId   harcamayı ekleyen (ödeyenden farklı olabilir)
 * @param actorName ekleyenin grup içindeki adı (bildirim metni için)
 */
public record GroupExpenseCreatedEvent(Long expenseId, Long groupId, String groupName, Long actorId, String actorName,
                                       Long paidByUserId, BigDecimal amount, String currency, String description,
                                       ExpenseCategory category, LocalDate expenseDate, List<ExpenseShareItem> shares)
        implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.expense.created";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
