package com.cuzdan.budget.job;

import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.BillStatus;
import com.cuzdan.budget.event.BillOverdueEvent;
import com.cuzdan.budget.repository.BillRepository;
import com.cuzdan.budget.service.UserCacheEvictor;
import java.time.Clock;
import java.time.LocalDate;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Her gün 00:20 (plan §12): son ödeme günü geçmiş PENDING faturaları OVERDUE yapar, her biri için bir kez
 * {@code bill.overdue}. Her fatura kendi transaction'ında: kullanıcı aynı anda öderse ({@code @Version})
 * yalnızca o fatura atlanır, ödeme kazanır.
 */
@Slf4j
@Component
public class BillOverdueJob extends AbstractJob {

    public static final String NAME = "billOverdueJob";

    private final BillRepository billRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final UserCacheEvictor userCaches;

    public BillOverdueJob(BillRepository billRepository, ApplicationEventPublisher eventPublisher,
                          TransactionTemplate transactionTemplate, UserCacheEvictor userCaches, Clock clock) {
        super(clock);
        this.billRepository = billRepository;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = transactionTemplate;
        this.userCaches = userCaches;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    @SchedulerLock(name = NAME, lockAtLeastFor = LOCK_AT_LEAST_FOR)
    public JobResult run() {
        return execute((today, counts) -> {
            int overdue = 0;
            int failed = 0;
            for (Long id : billRepository.findIdsToMarkOverdue(today)) {
                try {
                    if (Boolean.TRUE.equals(transactionTemplate.execute(status -> markOverdue(id, today)))) {
                        overdue++;
                    }
                } catch (RuntimeException e) {
                    failed++;
                    log.warn("Fatura gecikmiş olarak işaretlenemedi, sonraki çalışmada tekrar denenecek: billId={}", id, e);
                }
            }
            counts.put("overdue", overdue);
            counts.put("failed", failed);
        });
    }

    private boolean markOverdue(Long id, LocalDate today) {
        Bill bill = billRepository.findById(id).orElse(null);
        // Id listesi alındıktan sonra ödenmiş, silinmiş ya da tarihi ileri alınmış olabilir
        if (bill == null || bill.getStatus() != BillStatus.PENDING || !bill.getDueDate().isBefore(today)) {
            return false;
        }
        bill.markOverdue();
        userCaches.evict(bill.getUserId());   // dashboard'daki fatura durumu
        eventPublisher.publishEvent(new BillOverdueEvent(bill.getUserId(), bill.getId(), bill.getName(),
                bill.getAmount(), bill.getDueDate()));
        return true;
    }
}
