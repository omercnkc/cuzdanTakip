package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.response.AdminDashboardResponse;
import com.cuzdan.auth.service.AdminDashboardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Admin özet paneli (Faz 7.2). Yetki: gateway admin-paths + servis güvenlik zinciri + @PreAuthorize. */
@Tag(name = "Admin – Panel", description = "Toplu istatistikler")
@RestController
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final AdminDashboardService adminDashboardService;

    @Operation(summary = "Özet panel",
            description = "Kullanıcı sayıları + budget-service (S6) ve group-service (S7) istatistikleri. "
                    + "Bir servise ulaşılamazsa o bölümün alanları null döner.")
    @GetMapping("/api/admin/dashboard")
    public AdminDashboardResponse dashboard() {
        return adminDashboardService.dashboard();
    }
}
