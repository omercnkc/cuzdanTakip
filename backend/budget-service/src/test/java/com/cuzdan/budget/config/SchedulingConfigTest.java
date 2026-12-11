package com.cuzdan.budget.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.scheduling.support.CronExpression;

class SchedulingConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(SchedulingConfig.CronScheduling.class);

    @Test
    void zamanlamaVarsayilanOlarakAcik() {
        runner.run(context -> assertThat(context)
                .hasBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME));
    }

    @Test
    void jobsEnabledFalseIseCronlarKurulmaz() {
        runner.withPropertyValues("jobs.enabled=false").run(context -> assertThat(context)
                .doesNotHaveBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME));
    }

    @Test
    void cronTurkiyeSaatiyleYorumlanir() {
        // "Her gün 00:10" (SubscriptionChargeJob). Sunucu UTC'de: Türkiye 00:10 = UTC 21:10 (önceki gün)
        CronExpression daily = CronExpression.parse("0 10 0 * * *");
        Instant after = Instant.parse("2026-12-10T12:00:00Z");

        LocalDateTime nextInTurkey = daily.next(LocalDateTime.ofInstant(after, TimeConfig.BUSINESS_ZONE));
        Instant fires = nextInTurkey.atZone(ZoneId.of(TimeConfig.BUSINESS_ZONE_ID)).toInstant();

        assertThat(fires).isEqualTo(Instant.parse("2026-12-10T21:10:00Z"));
        // Saat dilimi verilmeseydi UTC 00:10'da, yani Türkiye'de 03:10'da çalışırdı
        assertThat(daily.next(LocalDateTime.ofInstant(after, ZoneId.of("UTC"))).toString())
                .isEqualTo("2026-12-11T00:10");
    }
}
