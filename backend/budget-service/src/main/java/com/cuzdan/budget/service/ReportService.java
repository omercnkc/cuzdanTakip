package com.cuzdan.budget.service;

import com.cuzdan.budget.config.TimeConfig;
import com.cuzdan.budget.dto.response.BudgetStatusResponse;
import com.cuzdan.budget.dto.response.report.ChartSeries;
import com.cuzdan.budget.dto.response.report.PieChartResponse;
import com.cuzdan.budget.dto.response.report.SeriesChartResponse;
import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.exception.BudgetErrorCode;
import com.cuzdan.budget.repository.ReportRepository;
import com.cuzdan.budget.repository.ReportRows.CategoryTotal;
import com.cuzdan.budget.repository.ReportRows.DayTotal;
import com.cuzdan.budget.repository.ReportRows.MethodTotal;
import com.cuzdan.budget.repository.ReportRows.MonthTotal;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.common.exception.BaseException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.cuzdan.budget.config.CacheNames;
import com.cuzdan.budget.config.UserScopedKeyGenerator;
import org.springframework.cache.annotation.Cacheable;

/**
 * Grafik verileri (plan §8.2, 4.1). Yanıtlar ApexCharts'ın beklediği biçimde: frontend dönüştürmeden çizer.
 * Sayı serileri iki ondalıklı; verisi olmayan ay ve günler 0 ile doldurulur. Tarih aralığı verilmezse bu ay.
 */
@Service
@RequiredArgsConstructor
public class ReportService {

    public static final int DEFAULT_TREND_MONTHS = 12;
    public static final int MAX_TREND_MONTHS = 24;

    static final String INCOME_SERIES = "Gelir";
    static final String EXPENSE_SERIES = "Gider";
    static final String LIMIT_SERIES = "Limit";
    static final String ACTUAL_SERIES = "Gerçekleşen";
    static final String NO_METHOD_KEY = "NONE";

    private static final Map<PaymentMethod, String> METHOD_LABELS = new EnumMap<>(Map.of(
            PaymentMethod.CASH, "Nakit",
            PaymentMethod.CARD, "Kart",
            PaymentMethod.TRANSFER, "Havale/EFT"));
    private static final String NO_METHOD_LABEL = "Belirtilmedi";
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final ReportRepository reportRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final BudgetService budgetService;
    private final Clock clock;

    /** Kategori dağılımı (donut). Tip verilmezse gider. */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.REPORT, keyGenerator = UserScopedKeyGenerator.NAME)
    public PieChartResponse categoryDistribution(Long userId, TransactionType type, LocalDate startDate,
                                                 LocalDate endDate) {
        Range range = range(startDate, endDate);
        List<CategoryTotal> rows = reportRepository.sumByCategory(userId, type != null ? type : TransactionType.EXPENSE,
                range.start(), range.end());
        return pie(rows, r -> String.valueOf(r.getCategoryId()), CategoryTotal::getName, CategoryTotal::getTotal,
                CategoryTotal::getColor);
    }

    /**
     * Son {@code months} ayın gelir ve gideri (bu ay dahil, eskiden yeniye). Kaydı olmayan aylar 0.
     * x ekseni "2026-01" biçiminde; Türkçe ay adını frontend yazar.
     */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.REPORT, keyGenerator = UserScopedKeyGenerator.NAME)
    public SeriesChartResponse monthlyTrend(Long userId, Integer months) {
        int count = months != null ? months : DEFAULT_TREND_MONTHS;
        YearMonth last = YearMonth.from(today());
        YearMonth first = last.minusMonths(count - 1L);

        Map<YearMonth, BigDecimal> income = new HashMap<>();
        Map<YearMonth, BigDecimal> expense = new HashMap<>();
        for (MonthTotal row : reportRepository.sumByMonth(userId, first.atDay(1), last.atEndOfMonth())) {
            YearMonth month = YearMonth.of(row.getYear(), row.getMonth());
            (row.getType() == TransactionType.INCOME ? income : expense).put(month, row.getTotal());
        }

        List<String> categories = new ArrayList<>(count);
        List<BigDecimal> incomeData = new ArrayList<>(count);
        List<BigDecimal> expenseData = new ArrayList<>(count);
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            categories.add(month.toString());
            incomeData.add(scaled(income.get(month)));
            expenseData.add(scaled(expense.get(month)));
        }
        return new SeriesChartResponse(categories,
                List.of(new ChartSeries(INCOME_SERIES, incomeData), new ChartSeries(EXPENSE_SERIES, expenseData)));
    }

    /**
     * Ayın günlük giderleri (alan grafiği). Ayın tüm günleri x ekseninde; geçmiş günler harcama yoksa 0,
     * bugünden sonraki günler null (henüz yaşanmadı: çizgi sıfıra düşmez, orada biter).
     */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.REPORT, keyGenerator = UserScopedKeyGenerator.NAME)
    public SeriesChartResponse dailySpending(Long userId, YearMonth period) {
        YearMonth month = period != null ? period : YearMonth.from(today());
        LocalDate today = today();
        Map<LocalDate, BigDecimal> byDay = reportRepository
                .sumExpensesByDay(userId, month.atDay(1), month.atEndOfMonth()).stream()
                .collect(Collectors.toMap(DayTotal::getDay, DayTotal::getTotal));

        List<String> categories = new ArrayList<>(month.lengthOfMonth());
        List<BigDecimal> data = new ArrayList<>(month.lengthOfMonth());
        for (LocalDate day = month.atDay(1); !day.isAfter(month.atEndOfMonth()); day = day.plusDays(1)) {
            categories.add(day.toString());
            data.add(day.isAfter(today) ? null : scaled(byDay.get(day)));
        }
        return new SeriesChartResponse(categories, List.of(new ChartSeries(EXPENSE_SERIES, data)));
    }

    /**
     * Kategori bütçeleri için limit ve gerçekleşen (yatay sütun). Toplam bütçe dahil değil: tek başına ölçeği
     * bozar, dashboard'da kendi kartı var. Sıra bütçe durumuyla aynı (kategori adına göre).
     */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.REPORT, keyGenerator = UserScopedKeyGenerator.NAME)
    public SeriesChartResponse budgetVsActual(Long userId, YearMonth period) {
        List<BudgetStatusResponse> budgets = budgetService.status(userId, period).stream()
                .filter(b -> b.category() != null)
                .toList();
        return new SeriesChartResponse(
                budgets.stream().map(b -> b.category().name()).toList(),
                List.of(new ChartSeries(LIMIT_SERIES, budgets.stream().map(BudgetStatusResponse::limitAmount).toList()),
                        new ChartSeries(ACTUAL_SERIES, budgets.stream().map(BudgetStatusResponse::spent).toList())));
    }

    /** Aktif aboneliklerin aylığa normalize maliyeti (pie). Durdurulan ve iptal edilenler maliyet değildir. */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.REPORT, keyGenerator = UserScopedKeyGenerator.NAME)
    public PieChartResponse subscriptionsBreakdown(Long userId) {
        List<Subscription> active = subscriptionRepository.findByUserIdOrderByNextBillingDateAscIdAsc(userId).stream()
                .filter(s -> s.getStatus() == SubscriptionStatus.ACTIVE)
                .sorted(Comparator.comparing(Subscription::getMonthlyCost).reversed().thenComparing(Subscription::getName))
                .toList();
        return pie(active, s -> String.valueOf(s.getId()), Subscription::getName, Subscription::getMonthlyCost,
                s -> s.getCategory().getColor());
    }

    /** Ödeme yöntemi dağılımı (donut). Tip verilmezse gider; yöntemi girilmemişler "Belirtilmedi". */
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheNames.REPORT, keyGenerator = UserScopedKeyGenerator.NAME)
    public PieChartResponse paymentMethods(Long userId, TransactionType type, LocalDate startDate, LocalDate endDate) {
        Range range = range(startDate, endDate);
        List<MethodTotal> rows = reportRepository.sumByPaymentMethod(userId,
                type != null ? type : TransactionType.EXPENSE, range.start(), range.end());
        return pie(rows, r -> r.getMethod() == null ? NO_METHOD_KEY : r.getMethod().name(),
                r -> r.getMethod() == null ? NO_METHOD_LABEL : METHOD_LABELS.get(r.getMethod()), MethodTotal::getTotal,
                r -> null);
    }

    // ---------- yardımcılar ----------

    private static <T> PieChartResponse pie(List<T> rows, Function<T, String> key, Function<T, String> label,
                                            Function<T, BigDecimal> value, Function<T, String> color) {
        List<String> colors = rows.stream().map(color).toList();
        boolean hasColors = !colors.isEmpty() && colors.stream().allMatch(c -> c != null);
        List<BigDecimal> series = rows.stream().map(value).map(ReportService::scaled).toList();
        return new PieChartResponse(
                rows.stream().map(key).toList(),
                rows.stream().map(label).toList(),
                series,
                hasColors ? colors : List.of(),
                series.stream().reduce(ZERO, BigDecimal::add));
    }

    private static BigDecimal scaled(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2);
    }

    /** İşlem listesiyle aynı kurallar: başlangıç ≤ bitiş, en fazla 2 yıl; eksik uç bu ayın başı / sonu. */
    private Range range(LocalDate startDate, LocalDate endDate) {
        YearMonth current = YearMonth.from(today());
        LocalDate start = startDate != null ? startDate : current.atDay(1);
        LocalDate end = endDate != null ? endDate : current.atEndOfMonth();
        if (start.isAfter(end)) {
            throw new BaseException(BudgetErrorCode.FILTER_INVALID_DATE_RANGE);
        }
        if (end.isAfter(start.plusYears(TransactionService.MAX_RANGE_YEARS))) {
            throw new BaseException(BudgetErrorCode.FILTER_DATE_RANGE_TOO_LONG, TransactionService.MAX_RANGE_YEARS);
        }
        return new Range(start, end);
    }

    private LocalDate today() {
        return TimeConfig.today(clock);
    }

    private record Range(LocalDate start, LocalDate end) {
    }
}
