package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.client.BudgetStatsClient;
import com.cuzdan.auth.client.BudgetStatsClient.BudgetStats;
import com.cuzdan.auth.client.GroupStatsClient;
import com.cuzdan.auth.client.GroupStatsClient.GroupStats;
import com.cuzdan.auth.dto.response.AdminDashboardResponse;
import com.cuzdan.auth.dto.response.MonthlyCountResponse;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class AdminDashboardServiceTest {

    // UTC 31 Aralık 22:30 = İstanbul'da 1 Ocak 01:30: "bu ay" Ocak 2027 olmalı
    private static final Instant NOW = Instant.parse("2026-12-31T22:30:00Z");

    private final UserRepository users = mock(UserRepository.class);
    private final BudgetStatsClient budget = mock(BudgetStatsClient.class);
    private final GroupStatsClient groups = mock(GroupStatsClient.class);
    private final AdminDashboardService service =
            new AdminDashboardService(users, budget, groups, Clock.fixed(NOW, ZoneOffset.UTC));

    private static Instant istanbulMidnight(String date) {
        return Instant.parse(date + "T00:00:00Z").minusSeconds(3 * 3600);
    }

    @Test
    void dashboard_combinesLocalCountsWithRemoteStats() {
        when(users.count()).thenReturn(100L);
        when(users.countByStatus(UserStatus.ACTIVE)).thenReturn(90L);
        when(users.countByStatus(UserStatus.BANNED)).thenReturn(3L);
        when(users.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                istanbulMidnight("2027-01-01"), istanbulMidnight("2027-02-01"))).thenReturn(4L);
        when(budget.stats()).thenReturn(new BudgetStats(1520L, 43L, 210L));
        when(groups.stats()).thenReturn(new GroupStats(12L, 9L, 300L));

        AdminDashboardResponse response = service.dashboard();

        assertThat(response.users()).isEqualTo(new AdminDashboardResponse.Users(100, 90, 3, 4));
        assertThat(response.budget()).isEqualTo(new AdminDashboardResponse.Budget(1520L, 43L, 210L));
        assertThat(response.groups()).isEqualTo(new AdminDashboardResponse.Groups(12L, 9L, 300L));
    }

    @Test
    void remoteFailures_leaveOnlyThatSectionEmpty() {
        when(budget.stats()).thenThrow(new IllegalStateException("Load balancer does not contain an instance"));
        when(groups.stats()).thenReturn(null);

        AdminDashboardResponse response = service.dashboard();

        assertThat(response.budget()).isEqualTo(new AdminDashboardResponse.Budget(null, null, null));
        assertThat(response.groups()).isEqualTo(new AdminDashboardResponse.Groups(null, null, null));
        assertThat(response.users()).isNotNull();
    }

    @Test
    void registrations_lastNMonthsOldestFirst_zeroFilled_istanbulBoundaries() {
        when(users.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(any(), any())).thenReturn(0L);
        when(users.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                istanbulMidnight("2026-12-01"), istanbulMidnight("2027-01-01"))).thenReturn(7L);

        List<MonthlyCountResponse> result = service.registrations(3);

        assertThat(result).containsExactly(
                new MonthlyCountResponse("2026-11", 0),
                new MonthlyCountResponse("2026-12", 7),
                new MonthlyCountResponse("2027-01", 0));
    }

    @Test
    void registrations_defaultIs12Months() {
        assertThat(service.registrations(null)).hasSize(12)
                .first().extracting(MonthlyCountResponse::month).isEqualTo("2026-02");
    }
}
