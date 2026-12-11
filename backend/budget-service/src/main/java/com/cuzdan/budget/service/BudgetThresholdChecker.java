package com.cuzdan.budget.service;

import com.cuzdan.budget.dto.response.BudgetStatusResponse.Level;
import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.event.BudgetThresholdExceededEvent;
import com.cuzdan.budget.repository.BudgetRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bütçe eşiği kontrolü (3.6). Gider eklenince, güncellenince ya da silinince çağıran servisin transaction'ı
 * içinde çalışır; ilgili ayın bütçelerinin ulaştığı seviyeyi hesaplar:
 * <ul>
 *   <li>Seviye, ekrandaki renkle aynı kuraldan gelir ({@link BudgetService#level}): WARNING → bütçenin uyarı
 *       eşiği (varsayılan 80), EXCEEDED → 100, NORMAL → 0</li>
 *   <li>Seviye {@code last_alert_level}'dan yüksekse {@link BudgetThresholdExceededEvent} yayınlanır ve seviye
 *       kaydedilir; aynı uyarı ikinci kez gitmez. %0'dan doğrudan aşıma çıkılırsa yalnızca 100 gider.</li>
 *   <li>Seviye düştüyse (gider silindi / küçüldü) sessizce indirilir: eşik yeniden aşılırsa yeniden uyarılır.</li>
 * </ul>
 * Olay commit'ten sonra işlenir (BudgetEventLogger, Faz 6'da RabbitMQ); gider rollback olursa uyarı gitmez.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BudgetThresholdChecker {

    private static final int EXCEEDED_LEVEL = 100;

    private final BudgetRepository budgetRepository;
    private final TransactionRepository transactionRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** Bir giderin tarihindeki ayı kontrol eder. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void check(Long userId, LocalDate expenseDate) {
        check(userId, List.of(expenseDate));
    }

    /**
     * Birden çok tarih (güncellemede eski ve yeni tarih): her ay bir kez, eskiden yeniye sırayla kontrol edilir.
     * Sabit sıra, iki istek farklı ayları kilitlerken birbirini beklemesini (kilitlenme) önler.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void check(Long userId, Collection<LocalDate> expenseDates) {
        TreeSet<YearMonth> months = new TreeSet<>();
        expenseDates.forEach(date -> months.add(YearMonth.from(date)));
        months.forEach(month -> checkMonth(userId, month));
    }

    private void checkMonth(Long userId, YearMonth month) {
        List<Budget> budgets = budgetRepository.findByPeriodForUpdate(userId, month.atDay(1));
        if (budgets.isEmpty()) {
            return;
        }
        MonthlySpending spending = MonthlySpending.load(transactionRepository, userId, month);
        for (Budget budget : budgets) {
            BigDecimal spent = spending.of(budget);
            int reached = alertLevel(BudgetService.level(spent, budget.getLimitAmount(), budget.getAlertThreshold()),
                    budget.getAlertThreshold());
            if (reached > budget.getLastAlertLevel()) {
                budget.setLastAlertLevel(reached);
                eventPublisher.publishEvent(toEvent(budget, spent, reached));
            } else if (reached < budget.getLastAlertLevel()) {
                log.debug("Bütçe uyarı seviyesi indirildi: budgetId={}, {} → {}", budget.getId(),
                        budget.getLastAlertLevel(), reached);
                budget.setLastAlertLevel(reached);
            }
        }
    }

    /** Eşik 100 ise WARNING ile EXCEEDED aynı seviyeye (100) düşer: "limit doldu" uyarısı bir kez gider. */
    static int alertLevel(Level level, int alertThreshold) {
        return switch (level) {
            case NORMAL -> 0;
            case WARNING -> alertThreshold;
            case EXCEEDED -> EXCEEDED_LEVEL;
        };
    }

    private static BudgetThresholdExceededEvent toEvent(Budget budget, BigDecimal spent, int level) {
        Long categoryId = budget.getCategory() != null ? budget.getCategory().getId() : null;
        String categoryName = budget.getCategory() != null ? budget.getCategory().getName() : null;
        return new BudgetThresholdExceededEvent(budget.getUserId(), budget.getId(), categoryId, categoryName,
                budget.getPeriodMonth(), budget.getLimitAmount(), spent,
                BudgetService.percent(spent, budget.getLimitAmount()), level);
    }
}
