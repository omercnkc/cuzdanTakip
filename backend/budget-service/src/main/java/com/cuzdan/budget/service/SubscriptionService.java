package com.cuzdan.budget.service;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.dto.request.SubscriptionRequest;
import com.cuzdan.budget.dto.response.SubscriptionListResponse;
import com.cuzdan.budget.dto.response.SubscriptionResponse;
import com.cuzdan.budget.entity.Category;
import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.mapper.SubscriptionMapper;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Abonelikler (plan §8.2).
 * <ul>
 *   <li>Sahiplik: başkasının aboneliği → 404</li>
 *   <li>Kategori: kullanıcıya görünür, GİDER tipinde ve aktif (değişmiyorsa pasif olabilir)</li>
 *   <li>Durum: ACTIVE ⇄ PAUSED, ikisinden de CANCELLED; CANCELLED son durum (düzenlenemez, silinebilir).
 *       Aynı duruma geçiş hata değildir (çift tıklama / tekrar gönderim güvenli)</li>
 *   <li>Tarihler: "bugün" Europe/Istanbul takvimine göre; geçmiş dönemler geriye dönük ücretlendirilmez</li>
 * </ul>
 * Silme fizikseldir; oluşmuş giderler kalır (transactions.source_ref_id'de FK yok, kayıtlar SUBSCRIPTION
 * kaynağıyla salt okunur kalır).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    /** GET /upcoming için gün sınırı (controller'da da @Max ile doğrulanır). */
    public static final int MAX_UPCOMING_DAYS = 365;

    private final SubscriptionRepository subscriptionRepository;
    private final CategoryRepository categoryRepository;
    private final SubscriptionMapper subscriptionMapper;
    private final Clock clock;

    /** Tüm abonelikler (status verilirse yalnızca o durumdakiler) + aktiflerin aylık/yıllık toplamı. */
    @Transactional(readOnly = true)
    public SubscriptionListResponse list(Long userId, SubscriptionStatus status) {
        List<Subscription> all = subscriptionRepository.findByUserIdOrderByNextBillingDateAscIdAsc(userId);

        List<Subscription> active = all.stream().filter(s -> s.getStatus() == SubscriptionStatus.ACTIVE).toList();
        BigDecimal yearlyTotal = active.stream().map(Subscription::getYearlyCost)
                .reduce(BigDecimal.ZERO, BigDecimal::add).setScale(2);

        List<SubscriptionResponse> items = all.stream()
                .filter(s -> status == null || s.getStatus() == status)
                .map(subscriptionMapper::toResponse)
                .toList();
        return new SubscriptionListResponse(items, active.size(), Subscription.toMonthly(yearlyTotal), yearlyTotal);
    }

    /** Bugünden itibaren {@code days} gün içinde yenilenecek aktif abonelikler (en yakın önce). */
    @Transactional(readOnly = true)
    public List<SubscriptionResponse> upcoming(Long userId, int days) {
        LocalDate until = today().plusDays(days);
        return subscriptionRepository.findUpcoming(userId, SubscriptionStatus.ACTIVE, until).stream()
                .map(subscriptionMapper::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SubscriptionResponse get(Long userId, Long id) {
        return subscriptionMapper.toResponse(findOwned(userId, id));
    }

    @Transactional
    public SubscriptionResponse create(Long userId, SubscriptionRequest request) {
        validateDates(request);
        Category category = resolveCategory(userId, request.categoryId(), null);
        Subscription subscription = subscriptionRepository.save(Subscription.create(userId, category,
                request.name(), request.amount(), request.billingCycle(), request.startDate(), request.endDate(),
                request.reminderDaysOrDefault(), request.autoCreateExpenseOrDefault(), today()));
        return subscriptionMapper.toResponse(subscription);
    }

    @Transactional
    public SubscriptionResponse update(Long userId, Long id, SubscriptionRequest request) {
        validateDates(request);
        Subscription subscription = findOwned(userId, id);
        requireNotCancelled(subscription);
        Category category = resolveCategory(userId, request.categoryId(), subscription.getCategory());
        subscription.update(category, request.name(), request.amount(), request.billingCycle(),
                request.startDate(), request.endDate(), request.reminderDaysOrDefault(),
                request.autoCreateExpenseOrDefault(), today());
        return subscriptionMapper.toResponse(subscription);
    }

    @Transactional
    public SubscriptionResponse changeStatus(Long userId, Long id, SubscriptionStatus target) {
        Subscription subscription = findOwned(userId, id);
        if (subscription.getStatus() == target) {
            return subscriptionMapper.toResponse(subscription);
        }
        requireNotCancelled(subscription);

        switch (target) {
            case PAUSED -> subscription.pause();
            case CANCELLED -> subscription.cancel();
            case ACTIVE -> {
                LocalDate today = today();
                if (subscription.hasEndedBefore(today)) {
                    throw new BusinessException(BudgetErrorCode.SUBSCRIPTION_ENDED);
                }
                subscription.resume(today);
            }
        }
        log.info("Abonelik durumu değişti: subscriptionId={}, userId={}, status={}", id, userId, target);
        return subscriptionMapper.toResponse(subscription);
    }

    /** Her durumda silinebilir; oluşmuş giderler kalır. */
    @Transactional
    public void delete(Long userId, Long id) {
        subscriptionRepository.delete(findOwned(userId, id));
    }

    private LocalDate today() {
        return TimeConfig.today(clock);
    }

    private static void validateDates(SubscriptionRequest request) {
        if (request.endDate() != null && request.endDate().isBefore(request.startDate())) {
            throw new BaseException(BudgetErrorCode.SUBSCRIPTION_END_BEFORE_START);
        }
    }

    private static void requireNotCancelled(Subscription subscription) {
        if (subscription.getStatus() == SubscriptionStatus.CANCELLED) {
            throw new ConflictException(BudgetErrorCode.SUBSCRIPTION_CANCELLED);
        }
    }

    private Subscription findOwned(Long userId, Long id) {
        return subscriptionRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.SUBSCRIPTION_NOT_FOUND));
    }

    /**
     * @param current güncellemede mevcut kategori. Değişmiyorsa pasif olması sorun değil (TransactionService
     *                ile aynı kural): sonradan pasifleşen kategorideki aboneliğin tutarı düzeltilebilsin.
     */
    private Category resolveCategory(Long userId, Long categoryId, Category current) {
        boolean unchanged = current != null && current.getId().equals(categoryId);
        Category category = unchanged ? current : categoryRepository.findVisibleById(categoryId, userId)
                .orElseThrow(() -> new ResourceNotFoundException(BudgetErrorCode.CATEGORY_NOT_FOUND));

        if (category.getType() != TransactionType.EXPENSE) {
            throw new BusinessException(BudgetErrorCode.SUBSCRIPTION_CATEGORY_NOT_EXPENSE);
        }
        if (!unchanged && !category.isActive()) {
            throw new BusinessException(BudgetErrorCode.CATEGORY_INACTIVE);
        }
        return category;
    }
}
