package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import com.cuzdan.group.entity.ExpenseCategory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Harcama düzenlendi (plan §5.2 A8, routing key: group.expense.updated). Harcamanın güncel halinin tamamını taşır:
 * budget-service {@code source_ref_id=expenseId} kayıtlarını bu listeyle eşitler (artık payı olmayanın kaydını
 * siler, yeni katılanınkini ekler). Fark yerine tam hal göndermek, olaylar sırasız ya da tekrar gelse bile
 * tüketicinin aynı sonuca varmasını kolaylaştırır.
 *
 * @param version harcamanın @Version değeri: tüketici eski bir olayı yenisinin üzerine yazmamak için kullanabilir
 */
public record GroupExpenseUpdatedEvent(Long expenseId, long version, Long groupId, String groupName, Long actorId,
                                       String actorName, Long paidByUserId, BigDecimal amount, String currency,
                                       String description, ExpenseCategory category, LocalDate expenseDate,
                                       List<ExpenseShareItem> shares) implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.expense.updated";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
