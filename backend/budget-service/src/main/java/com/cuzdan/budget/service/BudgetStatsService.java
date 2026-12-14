package com.cuzdan.budget.service;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.dto.response.BudgetStatsResponse;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import java.time.Clock;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** S6: admin paneli için toplu sayılar (auth-service Feign ile çağırır). Kullanıcı bazında hiçbir veri dönmez. */
@Service
@RequiredArgsConstructor
public class BudgetStatsService {

    private final TransactionRepository transactionRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public BudgetStatsResponse stats() {
        YearMonth month = YearMonth.from(TimeConfig.today(clock));
        return new BudgetStatsResponse(
                transactionRepository.count(),
                subscriptionRepository.countByStatus(SubscriptionStatus.ACTIVE),
                transactionRepository.countByTransactionDateBetween(month.atDay(1), month.atEndOfMonth()));
    }
}
