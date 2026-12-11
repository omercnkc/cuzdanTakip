package com.cuzdan.budget.job;

import com.cuzdan.budget.config.TimeConfig;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cron'ların tek yeri (ifadeler application.yml'da, {@code jobs.*.cron}). Job'lar proxy üzerinden çağrılır, bu
 * yüzden ShedLock kilidi devreye girer. Saatler Türkiye saatidir; {@code jobs.enabled=false} ise hiçbiri kurulmaz.
 * Zamanlayıcının tek iş parçacığı vardır: aynı dakikaya düşen job'lar sırayla çalışır.
 */
@Component
@RequiredArgsConstructor
public class JobScheduler {

    private final SubscriptionChargeJob subscriptionChargeJob;
    private final SubscriptionReminderJob subscriptionReminderJob;
    private final BillReminderJob billReminderJob;
    private final BillOverdueJob billOverdueJob;
    private final MonthlySummaryJob monthlySummaryJob;

    @Scheduled(cron = "${jobs.subscription-charge.cron}", zone = TimeConfig.BUSINESS_ZONE_ID)
    public void subscriptionCharge() {
        subscriptionChargeJob.run();
    }

    @Scheduled(cron = "${jobs.subscription-reminder.cron}", zone = TimeConfig.BUSINESS_ZONE_ID)
    public void subscriptionReminder() {
        subscriptionReminderJob.run();
    }

    @Scheduled(cron = "${jobs.bill-reminder.cron}", zone = TimeConfig.BUSINESS_ZONE_ID)
    public void billReminder() {
        billReminderJob.run();
    }

    @Scheduled(cron = "${jobs.bill-overdue.cron}", zone = TimeConfig.BUSINESS_ZONE_ID)
    public void billOverdue() {
        billOverdueJob.run();
    }

    @Scheduled(cron = "${jobs.monthly-summary.cron}", zone = TimeConfig.BUSINESS_ZONE_ID)
    public void monthlySummary() {
        monthlySummaryJob.run();
    }
}
