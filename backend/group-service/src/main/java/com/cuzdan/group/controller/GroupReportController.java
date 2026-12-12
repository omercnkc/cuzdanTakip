package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.response.report.PieChartResponse;
import com.cuzdan.group.dto.response.report.SeriesChartResponse;
import com.cuzdan.group.service.GroupReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Grup grafikleri (plan §8.3). Yanıt biçimleri budget-service raporlarıyla aynı (ApexCharts). */
@Tag(name = "Grup raporları", description = "Grup istatistik sekmesinin grafikleri")
@RestController
@RequestMapping("/api/groups/{groupId}/reports")
@RequiredArgsConstructor
public class GroupReportController {

    private final GroupReportService reportService;

    @Operation(summary = "Kategori dağılımı", description = "Donut: keys (FOOD...), labels, series, colors, total. "
            + "startDate/endDate (dahil, yyyy-MM-dd) verilmezse grubun tüm geçmişi.")
    @GetMapping("/category-distribution")
    public PieChartResponse categoryDistribution(
            @AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return reportService.categoryDistribution(groupId, currentUser.id(), startDate, endDate);
    }

    @Operation(summary = "Üye katkısı", description = "Sütun: categories = üye adları; series = Ödediği ve Payı.")
    @GetMapping("/member-contribution")
    public SeriesChartResponse memberContribution(
            @AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return reportService.memberContribution(groupId, currentUser.id(), startDate, endDate);
    }

    @Operation(summary = "Aylık harcama trendi", description = "Son N ay (bu ay dahil, varsayılan 12, en fazla 24); "
            + "harcamasız aylar 0. categories: [\"2026-01\", ...].")
    @GetMapping("/monthly-trend")
    public SeriesChartResponse monthlyTrend(
            @AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
            @RequestParam(required = false)
            @Min(value = 1, message = "Ay sayısı en az 1 olmalı")
            @Max(value = GroupReportService.MAX_TREND_MONTHS, message = "Ay sayısı en fazla 24 olabilir") Integer months) {
        return reportService.monthlyTrend(groupId, currentUser.id(), months);
    }
}
