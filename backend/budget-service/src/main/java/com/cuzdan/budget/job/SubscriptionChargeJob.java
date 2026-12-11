package com.cuzdan.budget.job;

import com.cuzdan.budget.repository.SubscriptionRepository;
import java.time.Clock;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.stereotype.Component;

/**
 * Her gün 00:10 (plan §12): ödemesi gelmiş aktif abonelikleri ücretlendirir, bitiş tarihi geçenleri iptal eder.
 * Ayrıntılar {@link SubscriptionCharger}'da; burada yalnızca liste ve hata yalıtımı var.
 */
@Slf4j
@Component
public class SubscriptionChargeJob extends AbstractJob {

    public static final String NAME = "subscriptionChargeJob";

    private final SubscriptionRepository subscriptionRepository;
    private final SubscriptionCharger charger;

    public SubscriptionChargeJob(SubscriptionRepository subscriptionRepository, SubscriptionCharger charger,
                                 Clock clock) {
        super(clock);
        this.subscriptionRepository = subscriptionRepository;
        this.charger = charger;
    }

    @Override
    public String name() {
        return NAME;
    }

    @Override
    @SchedulerLock(name = NAME, lockAtLeastFor = LOCK_AT_LEAST_FOR)
    public JobResult run() {
        return execute((today, counts) -> {
            int subscriptions = 0;
            int charged = 0;
            int cancelled = 0;
            int failed = 0;
            for (Long id : subscriptionRepository.findIdsToCharge(today)) {
                try {
                    SubscriptionCharger.Outcome outcome = charger.charge(id, today);
                    subscriptions++;
                    charged += outcome.charges();
                    cancelled += outcome.cancelled() ? 1 : 0;
                } catch (RuntimeException e) {
                    // Örn. kullanıcı aynı anda düzenledi (@Version). Ödeme günü geride kaldığı için ertesi çalışma telafi eder
                    failed++;
                    log.warn("Abonelik ücretlendirilemedi, sonraki çalışmada tekrar denenecek: subscriptionId={}", id, e);
                }
            }
            counts.put("subscriptions", subscriptions);
            counts.put("charged", charged);
            counts.put("cancelled", cancelled);
            counts.put("failed", failed);
        });
    }
}
