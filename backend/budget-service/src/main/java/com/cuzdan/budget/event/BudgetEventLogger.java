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

    @TransactionalEventListener
    public void onSubscriptionCharged(SubscriptionChargedEvent event) {
        log.info("Olay yayınlandı: {} userId={} subscriptionId={} billingDate={} transactionId={} next={}",
                SubscriptionChargedEvent.EVENT_TYPE, event.userId(), event.subscriptionId(), event.billingDate(),
                event.transactionId(), event.nextBillingDate());
    }

    @TransactionalEventListener
    public void onSubscriptionReminder(SubscriptionReminderEvent event) {
        log.info("Olay yayınlandı: {} userId={} subscriptionId={} billingDate={} daysLeft={}",
                SubscriptionReminderEvent.EVENT_TYPE, event.userId(), event.subscriptionId(), event.billingDate(),
                event.daysLeft());
    }

    @TransactionalEventListener
    public void onBillDueReminder(BillDueReminderEvent event) {
        log.info("Olay yayınlandı: {} userId={} billId={} dueDate={} daysLeft={}",
                BillDueReminderEvent.EVENT_TYPE, event.userId(), event.billId(), event.dueDate(), event.daysLeft());
    }

    @TransactionalEventListener
    public void onBillOverdue(BillOverdueEvent event) {
        log.info("Olay yayınlandı: {} userId={} billId={} dueDate={}",
                BillOverdueEvent.EVENT_TYPE, event.userId(), event.billId(), event.dueDate());
    }

    @TransactionalEventListener
    public void onMonthlySummaryReady(MonthlySummaryReadyEvent event) {
        log.info("Olay yayınlandı: {} userId={} period={} income={} expense={} net={} top={} budgets={}",
                MonthlySummaryReadyEvent.EVENT_TYPE, event.userId(), event.period(), event.totalIncome(),
                event.totalExpense(), event.net(),
                event.topCategory() == null ? null : event.topCategory().name(), event.budgets());
    }
}
