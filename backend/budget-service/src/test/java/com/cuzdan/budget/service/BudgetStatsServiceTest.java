package com.cuzdan.budget.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.dto.response.BudgetStatsResponse;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class BudgetStatsServiceTest {

    private final TransactionRepository transactions = mock(TransactionRepository.class);
    private final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);

    @Test
    void stats_countsOnly_monthIsIstanbulCalendar() {
        // UTC 30 Kasım 22:00 = İstanbul'da 1 Aralık 01:00: "bu ay" Aralık olmalı
        Clock clock = Clock.fixed(Instant.parse("2026-11-30T22:00:00Z"), ZoneOffset.UTC);
        when(transactions.count()).thenReturn(1520L);
        when(subscriptions.countByStatus(SubscriptionStatus.ACTIVE)).thenReturn(43L);
        when(transactions.countByTransactionDateBetween(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(210L);

        BudgetStatsResponse stats = new BudgetStatsService(transactions, subscriptions, clock).stats();

        assertThat(stats).isEqualTo(new BudgetStatsResponse(1520, 43, 210));
    }
}
