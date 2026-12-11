package com.cuzdan.budget.job;

import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.event.SubscriptionReminderEvent;
import com.cuzdan.budget.repository.SubscriptionRepository;
import java.time.Clock;
import java.time.LocalDate;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Her gün 09:00 (plan §12): sıradaki ödemesi tam {@code reminder_days_before} gün sonra olan aktif aboneliklere
 * hatırlatma. {@code reminder_days_before = 0} ayrıca hatırlatılmaz: ödeme günü 00:10'da gelen
 * {@code subscription.charged} bildirimi zaten haber verir. Bitiş tarihinden sonraya düşen (hiç olmayacak)
 * ödeme hatırlatılmaz.
 *
 * <p>Okuma transaction'ı içinde çalışır: olaylar commit sonrası dinleyicilere ulaşır (BudgetEventLogger, Faz 6'da RabbitMQ).
 */
@Component
public class SubscriptionReminderJob extends AbstractJob {

    public static final String NAME = "subscriptionReminderJob";
    /** ck_subscriptions_reminder: reminder_days_before 0–30. */
    static final int MAX_REMINDER_DAYS = 30;

    private final SubscriptionRepository subscriptionRepository;
    private final ApplicationEventPublisher eventPublisher;

    public SubscriptionReminderJob(SubscriptionRepository subscriptionRepository,
                                   ApplicationEventPublisher eventPublisher, Clock clock) {
        super(clock);
        this.subscriptionRepository = subscriptionRepository;
        this.eventPublisher = eventPublisher;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    @SchedulerLock(name = NAME, lockAtLeastFor = LOCK_AT_LEAST_FOR)
    @Transactional(readOnly = true)
    public JobResult run() {
        return execute((today, counts) -> {
            int reminded = 0;
            for (Subscription subscription : subscriptionRepository.findActiveBillingBetween(
                    today.plusDays(1), today.plusDays(MAX_REMINDER_DAYS))) {
                if (isReminderDay(subscription, today)) {
                    eventPublisher.publishEvent(new SubscriptionReminderEvent(subscription.getUserId(),
                            subscription.getId(), subscription.getName(), subscription.getAmount(),
                            subscription.getCurrency(), subscription.getNextBillingDate(),
                            subscription.getReminderDaysBefore()));
                    reminded++;
                }
            }
            counts.put("reminded", reminded);
        });
    }

    static boolean isReminderDay(Subscription subscription, LocalDate today) {
        int days = subscription.getReminderDaysBefore();
        LocalDate billingDate = subscription.getNextBillingDate();
        return days > 0 && billingDate.equals(today.plusDays(days)) && !subscription.hasEndedBefore(billingDate);
    }
}
