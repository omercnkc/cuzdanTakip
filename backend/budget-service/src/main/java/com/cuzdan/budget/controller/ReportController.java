package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.response.report.PieChartResponse;
import com.cuzdan.budget.dto.response.report.SeriesChartResponse;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.service.ReportService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Grafik verileri (ApexCharts biçiminde). Tarih aralığı verilmezse bu ay; en fazla 2 yıl. Ay parametreleri
 * "2026-12" biçiminde, verilmezse bu ay. Tüm kaynaklardaki (elle, abonelik, fatura, grup) kayıtlar dahildir.
 */
@Tag(name = "Raporlar", description = "Dashboard ve rapor grafikleri")
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @Operation(summary = "Kategori dağılımı", description = "Donut/pie: labels, series, colors (kategori renkleri), "
            + "büyükten küçüğe. type verilmezse EXPENSE.")
    @GetMapping("/category-distribution")
    public PieChartResponse categoryDistribution(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return reportService.categoryDistribution(currentUser.id(), type, startDate, endDate);
    }

    @Operation(summary = "Aylık gelir-gider trendi", description = "Son N ay (bu ay dahil), kaydı olmayan aylar 0. "
            + "categories: [\"2026-01\", ...], series: Gelir ve Gider.")
    @GetMapping("/monthly-trend")
    public SeriesChartResponse monthlyTrend(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(required = false)
            @Min(value = 1, message = "Ay sayısı en az 1 olmalı")
            @Max(value = ReportService.MAX_TREND_MONTHS, message = "Ay sayısı en fazla 24 olabilir") Integer months) {
        return reportService.monthlyTrend(currentUser.id(), months);
    }

    @Operation(summary = "Günlük harcama", description = "Ayın her günü; harcamasız geçmiş günler 0, gelecek günler null.")
    @GetMapping("/daily-spending")
    public SeriesChartResponse dailySpending(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
        return reportService.dailySpending(currentUser.id(), period);
    }

    @Operation(summary = "Bütçe vs gerçekleşen", description = "Kategori bütçeleri için Limit ve Gerçekleşen serileri "
            + "(yatay sütun). Toplam bütçe dahil değil.")
    @GetMapping("/budget-vs-actual")
    public SeriesChartResponse budgetVsActual(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
        return reportService.budgetVsActual(currentUser.id(), period);
    }

    @Operation(summary = "Abonelik maliyet dağılımı", description = "Aktif aboneliklerin aylığa normalize maliyeti (pie).")
    @GetMapping("/subscriptions-breakdown")
    public PieChartResponse subscriptionsBreakdown(@AuthenticationPrincipal CurrentUser currentUser) {
        return reportService.subscriptionsBreakdown(currentUser.id());
    }

    @Operation(summary = "Ödeme yöntemi dağılımı", description = "Donut; yöntemi girilmemişler \"Belirtilmedi\" (key NONE). "
            + "type verilmezse EXPENSE.")
    @GetMapping("/payment-methods")
    public PieChartResponse paymentMethods(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(required = false) TransactionType type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return reportService.paymentMethods(currentUser.id(), type, startDate, endDate);
    }
}
