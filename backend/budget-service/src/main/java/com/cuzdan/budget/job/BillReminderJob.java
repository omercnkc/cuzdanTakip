package com.cuzdan.budget.job;

import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.event.BillDueReminderEvent;
import com.cuzdan.budget.repository.BillRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Her gün 09:00 (plan §12): son ödeme gününe {@value #DAYS_BEFORE} gün kalan ve son günü bugün olan
 * ödenmemiş (PENDING) faturalara hatırlatma. Gecikmiş faturalar için ayrıca {@code bill.overdue} gider.
 */
@Component
public class BillReminderJob extends AbstractJob {

    public static final String NAME = "billReminderJob";
    static final int DAYS_BEFORE = 3;

    private final BillRepository billRepository;
    private final ApplicationEventPublisher eventPublisher;

    public BillReminderJob(BillRepository billRepository, ApplicationEventPublisher eventPublisher, Clock clock) {
        super(clock);
        this.billRepository = billRepository;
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
            int reminded = 0;
            for (Bill bill : billRepository.findPendingDueOn(List.of(today, today.plusDays(DAYS_BEFORE)))) {
                int daysLeft = (int) ChronoUnit.DAYS.between(today, bill.getDueDate());
                eventPublisher.publishEvent(new BillDueReminderEvent(bill.getUserId(), bill.getId(), bill.getName(),
                        bill.getAmount(), bill.getDueDate(), daysLeft));
                reminded++;
            }
            counts.put("reminded", reminded);
        });
    }
}
