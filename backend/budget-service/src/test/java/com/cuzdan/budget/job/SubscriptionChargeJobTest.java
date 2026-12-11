package com.cuzdan.budget.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.budget.repository.SubscriptionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@ExtendWith(MockitoExtension.class)
class SubscriptionChargeJobTest {

    /** UTC 21:10 = Türkiye'de ertesi gün 00:10: job "bugün"ü Türkiye takvimine göre almalı. */
    private static final Clock AT_TURKEY_MIDNIGHT = Clock.fixed(Instant.parse("2026-12-09T21:10:00Z"), ZoneOffset.UTC);
    private static final LocalDate TODAY = LocalDate.parse("2026-12-10");

    @Mock
    private SubscriptionRepository subscriptionRepository;
    @Mock
    private SubscriptionCharger charger;

    @Test
    void birAbonelikHataVerirseDigerleriIslenirSayilarDoner() {
        when(subscriptionRepository.findIdsToCharge(TODAY)).thenReturn(List.of(1L, 2L, 3L));
        when(charger.charge(1L, TODAY)).thenReturn(new SubscriptionCharger.Outcome(3, false));
        when(charger.charge(2L, TODAY)).thenThrow(new ObjectOptimisticLockingFailureException("Subscription", 2L));
        when(charger.charge(3L, TODAY)).thenReturn(new SubscriptionCharger.Outcome(0, true));

        JobResult result = new SubscriptionChargeJob(subscriptionRepository, charger, AT_TURKEY_MIDNIGHT).run();

        verify(charger).charge(3L, TODAY);
        assertThat(result.job()).isEqualTo("subscriptionChargeJob");
        assertThat(result.date()).isEqualTo(TODAY);
        assertThat(result.counts()).containsExactly(entry("subscriptions", 2), entry("charged", 3),
                entry("cancelled", 1), entry("failed", 1));
    }
}
