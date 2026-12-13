package com.cuzdan.budget.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Bütçe uyarı eşiğine ulaşıldı ya da limit aşıldı (plan §5.2 A13, routing key: budget.threshold.exceeded).
 * Faz 1–5'te Spring ApplicationEvent olarak yayınlanır; Faz 6'da bir adaptör EventEnvelope'a sarıp RabbitMQ'ya
 * gönderir. notification-service mesajı buradan kurar: "Market bütçenin %80'ine ulaştın" / "%100 aşıldı".
 *
 * @param categoryId   null = toplam bütçe
 * @param categoryName null = toplam bütçe (bildirim metni için; notification-service kategori tablosunu görmez)
 * @param alertLevel   ulaşılan seviye: bütçenin uyarı eşiği (varsayılan 80) ya da limit aşıldıysa 100
 * @param percent      harcanan / limit × 100, bir ondalık
 */
public record BudgetThresholdExceededEvent(Long userId, Long budgetId, Long categoryId, String categoryName,
                                           YearMonth period, BigDecimal limitAmount, BigDecimal spentAmount,
                                           BigDecimal percent, int alertLevel) implements IntegrationEvent {

    public static final String EVENT_TYPE = "budget.threshold.exceeded";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }

    /** Limit aşıldı mı (alertLevel 100); değilse uyarı eşiğine ulaşıldı. */
    public boolean exceeded() {
        return alertLevel == 100;
    }
}
