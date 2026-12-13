package com.cuzdan.notification.job;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cron tetikleyicileri. Job'lar bean proxy'si üzerinden çağrılır ki ShedLock kilidi devreye girsin. */
@Component
@RequiredArgsConstructor
public class JobScheduler {

    private final NotificationCleanupJob notificationCleanupJob;

    @Scheduled(cron = "${jobs.notification-cleanup.cron}", zone = "Europe/Istanbul")
    public void notificationCleanup() {
        notificationCleanupJob.run();
    }
}
