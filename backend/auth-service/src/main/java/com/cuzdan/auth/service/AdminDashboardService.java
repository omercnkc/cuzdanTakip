package com.cuzdan.auth.service;

import com.cuzdan.auth.client.BudgetStatsClient;
import com.cuzdan.auth.client.BudgetStatsClient.BudgetStats;
import com.cuzdan.auth.client.GroupStatsClient;
import com.cuzdan.auth.client.GroupStatsClient.GroupStats;
import com.cuzdan.auth.dto.response.AdminDashboardResponse;
import com.cuzdan.auth.dto.response.MonthlyCountResponse;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.repository.UserRepository;
import java.time.Clock;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin özet paneli (Faz 7.2, plan §14.3 A1). Kullanıcı sayıları auth_db'den; işlem, abonelik ve grup sayıları
 * Feign ile budget (S6) ve group-service'ten (S7). Uzak servis hatası paneli bozmaz: o bölüm null alanlarla döner
 * (fallback). Uzak çağrılar transaction dışında yapılır: 2 sn'lik zaman aşımı boyunca DB bağlantısı tutulmaz.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminDashboardService {

    public static final int DEFAULT_MONTHS = 12;
    public static final int MAX_MONTHS = 24;

    private final UserRepository userRepository;
    private final BudgetStatsClient budgetStatsClient;
    private final GroupStatsClient groupStatsClient;
    private final Clock clock;

    public AdminDashboardResponse dashboard() {
        BudgetStats budget = fetch("S6 budget-service", budgetStatsClient::stats, BudgetStats.UNAVAILABLE);
        GroupStats groups = fetch("S7 group-service", groupStatsClient::stats, GroupStats.UNAVAILABLE);
        return new AdminDashboardResponse(
                userCounts(),
                new AdminDashboardResponse.Budget(budget.totalTransactions(), budget.totalSubscriptions(),
                        budget.monthlyVolume()),
                new AdminDashboardResponse.Groups(groups.totalGroups(), groups.activeGroups(),
                        groups.totalGroupExpenses()));
    }

    /**
     * Son N ayın (bu ay dahil, eskiden yeniye) aylık kayıt sayısı; kayıt olmayan aylar 0. Ay sınırları Istanbul
     * takvimine göre. Her ay için created_at index'ini kullanan bir COUNT sorgusu: MySQL'de saat dilimi çevirerek
     * GROUP BY yapmak (CONVERT_TZ) sunucuda saat dilimi tablolarının yüklü olmasını gerektirirdi.
     */
    @Transactional(readOnly = true)
    public List<MonthlyCountResponse> registrations(Integer months) {
        int count = months == null ? DEFAULT_MONTHS : months;
        YearMonth current = currentMonth();
        List<MonthlyCountResponse> result = new ArrayList<>(count);
        for (YearMonth month = current.minusMonths(count - 1L); !month.isAfter(current); month = month.plusMonths(1)) {
            result.add(new MonthlyCountResponse(month.toString(), registeredIn(month)));
        }
        return result;
    }

    private AdminDashboardResponse.Users userCounts() {
        return new AdminDashboardResponse.Users(
                userRepository.count(),
                userRepository.countByStatus(UserStatus.ACTIVE),
                userRepository.countByStatus(UserStatus.BANNED),
                registeredIn(currentMonth()));
    }

    private long registeredIn(YearMonth month) {
        return userRepository.countByCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                AdminUserService.startOfDay(month.atDay(1)), AdminUserService.startOfDay(month.plusMonths(1).atDay(1)));
    }

    private YearMonth currentMonth() {
        return YearMonth.now(clock.withZone(AdminUserService.BUSINESS_ZONE));
    }

    /** Fallback: her türlü hata (servis kapalı, zaman aşımı, 4xx/5xx) loglanır ve boş değer döner. */
    private static <T> T fetch(String name, Supplier<T> call, T unavailable) {
        try {
            T value = call.get();
            return value != null ? value : unavailable;
        } catch (RuntimeException ex) {
            log.warn("{} istatistikleri alınamadı, panelde boş gösterilecek: {}", name, ex.toString());
            return unavailable;
        }
    }
}
