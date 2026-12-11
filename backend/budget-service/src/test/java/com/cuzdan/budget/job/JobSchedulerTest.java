package com.cuzdan.budget.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.cuzdan.budget.config.SchedulingConfigAccess;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.support.SimpleTriggerContext;

/**
 * Cron'ların gerçek application.yml değerleriyle ve Türkiye saatiyle kurulduğunu sınar (3.9). Diğer testlerde
 * zamanlama kapalı olduğundan (jobs.enabled=false) bu bağlantıyı yalnızca bu test görür.
 */
class JobSchedulerTest {

    /** UTC 2026-12-09 20:00 = Türkiye 23:00: sıradaki çalışmalar ertesi gün (10 Aralık) Türkiye saatiyle. */
    private static final Clock BEFORE_TURKEY_MIDNIGHT = Clock.fixed(Instant.parse("2026-12-09T20:00:00Z"), ZoneOffset.UTC);

    private final SubscriptionChargeJob subscriptionChargeJob = mock(SubscriptionChargeJob.class);
    private final SubscriptionReminderJob subscriptionReminderJob = mock(SubscriptionReminderJob.class);
    private final BillReminderJob billReminderJob = mock(BillReminderJob.class);
    private final BillOverdueJob billOverdueJob = mock(BillOverdueJob.class);
    private final MonthlySummaryJob monthlySummaryJob = mock(MonthlySummaryJob.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> context.getEnvironment().getPropertySources().addLast(applicationYml()))
            .withUserConfiguration(SchedulingConfigAccess.cronScheduling(), JobScheduler.class)
            .withBean(SubscriptionChargeJob.class, () -> subscriptionChargeJob)
            .withBean(SubscriptionReminderJob.class, () -> subscriptionReminderJob)
            .withBean(BillReminderJob.class, () -> billReminderJob)
            .withBean(BillOverdueJob.class, () -> billOverdueJob)
            .withBean(MonthlySummaryJob.class, () -> monthlySummaryJob);

    @Test
    void besCronTurkiyeSaatiyleKurulur() {
        runner.run(context -> {
            Map<String, CronTask> tasks = cronTasks(context.getBean(ScheduledTaskHolder.class));

            assertThat(tasks).containsOnlyKeys("subscriptionCharge", "billOverdue", "subscriptionReminder",
                    "billReminder", "monthlySummary");
            // Türkiye saati → UTC: 00:10 = 21:10, 00:20 = 21:20, 09:00 = 06:00
            assertThat(nextRun(tasks.get("subscriptionCharge"))).isEqualTo("2026-12-09T21:10:00Z");
            assertThat(nextRun(tasks.get("billOverdue"))).isEqualTo("2026-12-09T21:20:00Z");
            assertThat(nextRun(tasks.get("subscriptionReminder"))).isEqualTo("2026-12-10T06:00:00Z");
            assertThat(nextRun(tasks.get("billReminder"))).isEqualTo("2026-12-10T06:00:00Z");
            // Ayın 1'i 08:00 Türkiye = 05:00 UTC; sıradaki 1 Ocak 2027
            assertThat(nextRun(tasks.get("monthlySummary"))).isEqualTo("2027-01-01T05:00:00Z");
        });
    }

    @Test
    void herCronKendiJobunuCalistirir() {
        runner.run(context -> {
            Map<String, CronTask> tasks = cronTasks(context.getBean(ScheduledTaskHolder.class));

            tasks.get("subscriptionCharge").getRunnable().run();
            tasks.get("billOverdue").getRunnable().run();
            tasks.get("subscriptionReminder").getRunnable().run();
            tasks.get("billReminder").getRunnable().run();
            tasks.get("monthlySummary").getRunnable().run();

            verify(subscriptionChargeJob).run();
            verify(billOverdueJob).run();
            verify(subscriptionReminderJob).run();
            verify(billReminderJob).run();
            verify(monthlySummaryJob).run();
        });
    }

    @Test
    void jobsEnabledFalseIseHicbiriKurulmaz() {
        runner.withPropertyValues("jobs.enabled=false").run(context ->
                assertThat(context).doesNotHaveBean(ScheduledTaskHolder.class));
    }

    private static Map<String, CronTask> cronTasks(ScheduledTaskHolder holder) {
        return holder.getScheduledTasks().stream()
                .map(ScheduledTask::getTask)
                .filter(CronTask.class::isInstance)
                .map(CronTask.class::cast)
                // ör. "com.cuzdan.budget.job.JobScheduler.subscriptionCharge"
                .collect(Collectors.toMap(task -> task.toString().substring(task.toString().lastIndexOf('.') + 1),
                        task -> task));
    }

    private static String nextRun(CronTask task) {
        return task.getTrigger().nextExecution(new SimpleTriggerContext(BEFORE_TURKEY_MIDNIGHT)).toString();
    }

    private static PropertySource<?> applicationYml() {
        try {
            return new YamlPropertySourceLoader().load("application.yml", new ClassPathResource("application.yml"))
                    .getFirst();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
