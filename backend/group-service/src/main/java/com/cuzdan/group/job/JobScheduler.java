package com.cuzdan.group.job;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Cron tetikleyicileri. Job'lar bean proxy'si üzerinden çağrılır ki ShedLock kilidi devreye girsin. */
@Component
@RequiredArgsConstructor
public class JobScheduler {

    private final InvitationExpiryJob invitationExpiryJob;

    @Scheduled(cron = "${jobs.invitation-expiry.cron}", zone = "Europe/Istanbul")
    public void invitationExpiry() {
        invitationExpiryJob.run();
    }
}
