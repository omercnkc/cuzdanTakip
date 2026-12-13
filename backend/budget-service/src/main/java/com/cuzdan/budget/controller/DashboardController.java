package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.response.DashboardSummaryResponse;
import com.cuzdan.budget.service.DashboardService;
import com.cuzdan.budget.service.GroupSummaryService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Dashboard", description = "Ana sayfa özeti")
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;
    private final GroupSummaryService groupSummaryService;

    @Operation(summary = "Dashboard özeti",
            description = "Seçilen ayın gelir / gider / net ve bütçe kullanımı; bugünden 7 gün içindeki abonelikler ve "
                    + "ödenmemiş faturalar (gecikmişler dahil); son 5 işlem; grup borç/alacak özeti "
                    + "(group-service'e ulaşılamazsa groupSummary null). period verilmezse bu ay.")
    @GetMapping("/summary")
    public DashboardSummaryResponse summary(
            @AuthenticationPrincipal CurrentUser currentUser,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
        // Kişisel kısım önbellekten gelebilir; grup özeti önbelleğe girmez, her istekte group-service'e sorulur
        return dashboardService.summary(currentUser.id(), period)
                .withGroupSummary(groupSummaryService.find(currentUser.id()));
    }
}
