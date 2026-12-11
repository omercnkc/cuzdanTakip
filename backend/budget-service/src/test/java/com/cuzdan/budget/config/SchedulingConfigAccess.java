package com.cuzdan.budget.config;

/** Başka paketteki testlerin paket-özel {@link SchedulingConfig.CronScheduling} yapılandırmasına erişimi. */
public final class SchedulingConfigAccess {

    private SchedulingConfigAccess() {
    }

    public static Class<?> cronScheduling() {
        return SchedulingConfig.CronScheduling.class;
    }
}
