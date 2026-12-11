package com.cuzdan.budget.job;

import com.cuzdan.budget.config.TimeConfig;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import lombok.extern.slf4j.Slf4j;

/**
 * Job'ların ortak iskeleti: "bugün"ü Türkiye saatine göre alır, başlangıç/bitiş/sayıları loglar (plan §12).
 * Alt sınıf {@code run()}'ı kendi {@code @SchedulerLock} adıyla ezip {@link #execute} çağırır; kilit adı her
 * job'da sabit olmalı, bu yüzden açıklama burada değil alt sınıftadır.
 */
@Slf4j
abstract class AbstractJob implements ScheduledJob {

    /**
     * İki kopyanın saatleri birkaç saniye kayık olabilir: ilki 00:10:00'da işi bitirip kilidi bıraksa, ikincisi
     * 00:10:02'de aynı işi (ör. hatırlatmaları) tekrar yapardı. Kilit en az bu süre tutulur.
     */
    static final String LOCK_AT_LEAST_FOR = "PT1M";

    private final Clock clock;

    AbstractJob(Clock clock) {
        this.clock = clock;
    }

    JobResult execute(BiConsumer<LocalDate, Map<String, Integer>> body) {
        long started = System.nanoTime();
        LocalDate today = TimeConfig.today(clock);
        log.info("Job başladı: {} tarih={}", name(), today);
        Map<String, Integer> counts = new LinkedHashMap<>();
        body.accept(today, counts);
        long durationMs = (System.nanoTime() - started) / 1_000_000;
        log.info("Job bitti: {} tarih={} {} süre={}ms", name(), today, counts, durationMs);
        return new JobResult(name(), today, Collections.unmodifiableMap(counts), durationMs);
    }
}
