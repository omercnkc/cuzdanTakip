package com.cuzdan.budget.job;

import com.cuzdan.budget.event.MonthlySummaryReadyEvent;
import com.cuzdan.budget.service.MonthlySummaryService;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Her ayın 1'i 08:00 (plan §12): geçen ay işlemi ya da bütçesi olan her kullanıcı için gelir / gider / net, en
 * çok harcanan kategori ve bütçe durumu; kullanıcı başına bir {@code monthly.summary.ready}.
 * <p>
 * Okuma transaction'ı içinde: olaylar commit sonrası dinleyicilere ulaşır (BudgetEventLogger, Faz 6'da RabbitMQ).
 * Aynı ay iki kez çalıştırılırsa (yalnızca dev'deki elle tetikleme) özet iki kez gider; cron ayda bir çalışır ve
 * ShedLock iki kopyanın aynı anda çalışmasını engeller.
 */
@Component
public class MonthlySummaryJob extends AbstractJob {

    public static final String NAME = "monthlySummaryJob";

    private final MonthlySummaryService monthlySummaryService;
    private final ApplicationEventPublisher eventPublisher;

    public MonthlySummaryJob(MonthlySummaryService monthlySummaryService, ApplicationEventPublisher eventPublisher,
                             Clock clock) {
        super(clock);
        this.monthlySummaryService = monthlySummaryService;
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
            YearMonth lastMonth = YearMonth.from(today).minusMonths(1);
            List<MonthlySummaryReadyEvent> summaries = monthlySummaryService.summarize(lastMonth);
            summaries.forEach(eventPublisher::publishEvent);
            counts.put("users", summaries.size());
        });
    }
}
