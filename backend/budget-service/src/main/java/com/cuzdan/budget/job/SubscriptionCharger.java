package com.cuzdan.budget.job;

import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.entity.Transaction;
import com.cuzdan.budget.event.SubscriptionChargedEvent;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.budget.service.BudgetThresholdChecker;
import com.cuzdan.budget.service.UserCacheEvictor;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tek bir aboneliğin ücretlendirilmesi, kendi transaction'ında (SubscriptionChargeJob her abonelik için ayrı
 * çağırır: biri hata verirse yalnızca o geri alınır, ertesi çalışmada tekrar denenir).
 *
 * <ul>
 *   <li><b>Telafi:</b> ödeme günü bugüne kadar gelmiş her dönem tek tek işlenir. Servis 3 gün kapalı kaldıysa
 *       haftalık abonelikte 3 gün önceki dönem de yazılır; gider tarihi o dönemin günüdür, bugün değil.</li>
 *   <li><b>Bitiş tarihi:</b> bitiş tarihinden sonraya düşen dönem ücretlendirilmez. Bitiş tarihi bugünden önceyse
 *       abonelik CANCELLED olur.</li>
 *   <li><b>Tekrar yazma yok:</b> gider kayıtları ile ileri alınan {@code next_billing_date} aynı commit'te yazılır;
 *       iş yarıda kalırsa ikisi birlikte geri alınır. Kullanıcı aynı anda aboneliği değiştirirse {@code @Version}
 *       çakışması job'un yazmasını reddeder.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SubscriptionCharger {

    private final SubscriptionRepository subscriptionRepository;
    private final TransactionRepository transactionRepository;
    private final BudgetThresholdChecker budgetThresholdChecker;
    private final ApplicationEventPublisher eventPublisher;
    private final UserCacheEvictor userCaches;

    /** Ücretlendirilen dönem sayısı ve abonelik iptal edildi mi. */
    public record Outcome(int charges, boolean cancelled) {
        static final Outcome NONE = new Outcome(0, false);
    }

    @Transactional
    public Outcome charge(Long subscriptionId, LocalDate today) {
        Subscription subscription = subscriptionRepository.findById(subscriptionId).orElse(null);
        // Id listesi alındıktan sonra kullanıcı silmiş ya da durdurmuş olabilir
        if (subscription == null || subscription.getStatus() != SubscriptionStatus.ACTIVE) {
            return Outcome.NONE;
        }

        List<LocalDate> expenseDates = new ArrayList<>();
        int charges = 0;
        while (!subscription.getNextBillingDate().isAfter(today)
                && !subscription.hasEndedBefore(subscription.getNextBillingDate())) {
            LocalDate billingDate = subscription.getNextBillingDate();
            Long transactionId = null;
            if (subscription.isAutoCreateExpense()) {
                transactionId = transactionRepository.save(Transaction.createForSubscription(
                        subscription.getUserId(), subscription.getId(), subscription.getCategory(),
                        subscription.getAmount(), billingDate, subscription.getName())).getId();
                expenseDates.add(billingDate);
            }
            subscription.advance();
            eventPublisher.publishEvent(new SubscriptionChargedEvent(subscription.getUserId(), subscription.getId(),
                    subscription.getName(), subscription.getAmount(), subscription.getCurrency(), billingDate,
                    transactionId, subscription.getNextBillingDate()));
            charges++;
        }

        boolean cancelled = subscription.hasEndedBefore(today);
        if (cancelled) {
            subscription.cancel();
            log.info("Aboneliğin bitiş tarihi geçti, iptal edildi: subscriptionId={}, userId={}, endDate={}",
                    subscription.getId(), subscription.getUserId(), subscription.getEndDate());
        }
        if (!expenseDates.isEmpty()) {
            budgetThresholdChecker.check(subscription.getUserId(), expenseDates);
        }
        if (charges > 0 || cancelled) {
            userCaches.evict(subscription.getUserId());   // yeni gider, ilerleyen ödeme tarihi ya da iptal
        }
        return new Outcome(charges, cancelled);
    }
}
