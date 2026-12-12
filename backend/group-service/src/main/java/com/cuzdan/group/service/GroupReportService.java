package com.cuzdan.group.service;

import static com.cuzdan.group.exception.GroupErrorCode.FILTER_INVALID_DATE_RANGE;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.group.config.TimeConfig;
import com.cuzdan.group.dto.response.report.ChartSeries;
import com.cuzdan.group.dto.response.report.PieChartResponse;
import com.cuzdan.group.dto.response.report.SeriesChartResponse;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.repository.GroupReportRepository;
import com.cuzdan.group.repository.GroupReportRepository.CategoryTotal;
import com.cuzdan.group.repository.GroupReportRepository.MonthTotal;
import com.cuzdan.group.repository.GroupReportRepository.UserTotal;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Grup grafikleri (plan §8.3, ekran 11 "İstatistik" sekmesi). Okuma yetkisi: aktif üye (arşivli grupta da).
 * <p>
 * Tarih aralığı verilmezse grubun tüm geçmişi alınır (kişisel raporlardaki "bu ay" varsayılanından farklı: grup
 * çoğu zaman bir tatil ya da dönem için kurulur, toplam resim önemlidir). Yanıt biçimleri budget-service ile aynı.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GroupReportService {

    public static final int DEFAULT_TREND_MONTHS = 12;
    public static final int MAX_TREND_MONTHS = 24;
    static final String PAID_SERIES = "Ödediği";
    static final String SHARE_SERIES = "Payı";
    static final String EXPENSE_SERIES = "Harcama";

    /** Uç verilmezse sorguya giden sınırlar: "between" her zaman iki uçla yazılabilsin (null parametre yok). */
    private static final LocalDate MIN_DATE = LocalDate.of(1900, 1, 1);
    private static final LocalDate MAX_DATE = LocalDate.of(9999, 12, 31);
    private static final BigDecimal ZERO = GroupBalanceService.ZERO;

    private final GroupReportRepository reportRepository;
    private final GroupMemberRepository memberRepository;
    private final GroupAccessService access;
    private final Clock clock;

    /** Donut: kategoriye göre toplam harcama, büyükten küçüğe; harcaması olmayan kategori görünmez. */
    public PieChartResponse categoryDistribution(Long groupId, Long userId, LocalDate startDate, LocalDate endDate) {
        access.requireMember(groupId, userId);
        validate(startDate, endDate);
        List<CategoryTotal> rows = reportRepository.sumByCategory(groupId, from(startDate), to(endDate)).stream()
                .sorted(Comparator.comparing(CategoryTotal::getTotal).reversed()
                        .thenComparing(r -> r.getCategory().name()))
                .toList();
        return new PieChartResponse(
                rows.stream().map(r -> r.getCategory().name()).toList(),
                rows.stream().map(r -> r.getCategory().label()).toList(),
                rows.stream().map(r -> scaled(r.getTotal())).toList(),
                rows.stream().map(r -> r.getCategory().color()).toList(),
                scaled(rows.stream().map(CategoryTotal::getTotal).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    /**
     * Sütun: her kişinin ödediği ile payı yan yana (ödediği − payı = harcamalardan gelen bakiye; ödemeler hariç).
     * x ekseni: aktif üyeler ve hareketi olan ayrılmış üyeler, katılma sırasıyla.
     */
    public SeriesChartResponse memberContribution(Long groupId, Long userId, LocalDate startDate, LocalDate endDate) {
        access.requireMember(groupId, userId);
        validate(startDate, endDate);
        Map<Long, BigDecimal> paid = toMap(reportRepository.sumPaidByUser(groupId, from(startDate), to(endDate)));
        Map<Long, BigDecimal> shares = toMap(reportRepository.sumSharesByUser(groupId, from(startDate), to(endDate)));

        List<GroupMember> members = memberRepository.findByGroupId(groupId).stream()
                .filter(m -> m.isActive() || paid.containsKey(m.getUserId()) || shares.containsKey(m.getUserId()))
                .sorted(Comparator.comparing(GroupMember::getJoinedAt).thenComparing(GroupMember::getUserId))
                .toList();
        return new SeriesChartResponse(
                members.stream().map(GroupMember::getDisplayName).toList(),
                List.of(new ChartSeries(PAID_SERIES, members.stream().map(m -> scaled(paid.get(m.getUserId()))).toList()),
                        new ChartSeries(SHARE_SERIES,
                                members.stream().map(m -> scaled(shares.get(m.getUserId()))).toList())));
    }

    /** Çizgi: son {@code months} ayın toplam harcaması (bu ay dahil, eskiden yeniye); harcamasız aylar 0. */
    public SeriesChartResponse monthlyTrend(Long groupId, Long userId, Integer months) {
        access.requireMember(groupId, userId);
        int count = months != null ? months : DEFAULT_TREND_MONTHS;
        YearMonth last = YearMonth.from(TimeConfig.today(clock));
        YearMonth first = last.minusMonths(count - 1L);
        Map<YearMonth, BigDecimal> byMonth = reportRepository
                .sumByMonth(groupId, first.atDay(1), last.atEndOfMonth()).stream()
                .collect(Collectors.toMap(r -> YearMonth.of(r.getYear(), r.getMonth()), MonthTotal::getTotal));

        List<String> categories = new ArrayList<>(count);
        List<BigDecimal> data = new ArrayList<>(count);
        for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
            categories.add(month.toString());
            data.add(scaled(byMonth.get(month)));
        }
        return new SeriesChartResponse(categories, List.of(new ChartSeries(EXPENSE_SERIES, data)));
    }

    private static void validate(LocalDate start, LocalDate end) {
        if (start != null && end != null && start.isAfter(end)) {
            throw new BaseException(FILTER_INVALID_DATE_RANGE);
        }
    }

    private static LocalDate from(LocalDate start) {
        return start != null ? start : MIN_DATE;
    }

    private static LocalDate to(LocalDate end) {
        return end != null ? end : MAX_DATE;
    }

    private static Map<Long, BigDecimal> toMap(List<UserTotal> rows) {
        return rows.stream().collect(Collectors.toMap(UserTotal::getUserId, UserTotal::getTotal));
    }

    /** null (veri yok) → 0.00; SUM sonucunun ölçeği 2'ye sabitlenir. */
    private static BigDecimal scaled(BigDecimal value) {
        return value == null ? ZERO : value.setScale(2);
    }
}
