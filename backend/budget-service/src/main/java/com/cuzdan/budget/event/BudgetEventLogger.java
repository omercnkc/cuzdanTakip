package com.cuzdan.budget.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Faz 6'ya kadar olayların gerçekten (ve yalnızca commit sonrası) yayınlandığını log'da görmek için.
 * AFTER_COMMIT varsayılan fazdır: gider kaydı rollback olursa uyarı da gitmez. Faz 6'daki RabbitMQ adaptörü
 * aynı mekanizmayla dinleyecek.
 */
@Slf4j
@Component
public class BudgetEventLogger {

    @TransactionalEventListener
    public void onThresholdExceeded(BudgetThresholdExceededEvent event) {
        log.info("Olay yayınlandı: {} userId={} budgetId={} period={} level={} percent={}",
                BudgetThresholdExceededEvent.EVENT_TYPE, event.userId(), event.budgetId(), event.period(),
                event.alertLevel(), event.percent());
    }
}
