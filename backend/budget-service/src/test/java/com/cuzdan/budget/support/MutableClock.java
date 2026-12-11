package com.cuzdan.budget.support;

import com.cuzdan.budget.config.TimeConfig;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Testte ileri sarılabilen saat: job senaryoları "servis 3 gün kapalı kaldı" gibi günleri taklit eder.
 * {@link #withZone} aynı anı paylaşan bir görünüm döner; TimeConfig.today(clock) de güncel günü görür.
 */
public final class MutableClock extends Clock {

    private final AtomicReference<Instant> instant;
    private final ZoneId zone;

    public MutableClock() {
        this(new AtomicReference<>(Instant.now()), ZoneOffset.UTC);
    }

    private MutableClock(AtomicReference<Instant> instant, ZoneId zone) {
        this.instant = instant;
        this.zone = zone;
    }

    /** Türkiye'de verilen günün öğlesi (gün sınırlarından uzak). */
    public void setToday(LocalDate date) {
        instant.set(date.atTime(12, 0).atZone(TimeConfig.BUSINESS_ZONE).toInstant());
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(instant, zone);
    }

    @Override
    public Instant instant() {
        return instant.get();
    }
}
