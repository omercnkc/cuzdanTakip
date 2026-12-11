package com.cuzdan.budget.job;

/**
 * Zamanlanmış bir iş (plan §12). Hem {@link JobScheduler} (cron) hem dev profilindeki {@code JobController}
 * {@link #run()}'ı bean proxy'si üzerinden çağırır; böylece ikisi de aynı ShedLock kilidinden geçer.
 */
public interface ScheduledJob {

    /** Kilit adı ve elle tetikleme yolundaki ad ({@code /internal/jobs/{name}/run}). */
    String name();

    /** İşi çalıştırır. Kilit başka bir kopyadaysa ShedLock metodu çalıştırmaz ve {@code null} döner. */
    JobResult run();
}
