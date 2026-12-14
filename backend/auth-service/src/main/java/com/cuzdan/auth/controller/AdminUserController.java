package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.request.AdminUserFilter;
import com.cuzdan.auth.dto.request.UpdateUserRoleRequest;
import com.cuzdan.auth.dto.request.UpdateUserStatusRequest;
import com.cuzdan.auth.dto.response.MonthlyCountResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.service.AdminDashboardService;
import com.cuzdan.auth.service.AdminUserService;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin kullanıcı yönetimi (Faz 7.1). Yetki üç katmanda kontrol edilir: gateway (admin-paths), servisin güvenlik
 * zinciri (/api/admin/** → hasRole ADMIN) ve buradaki @PreAuthorize. Yanıtlar yalnızca hesap bilgisidir.
 */
@Tag(name = "Admin – Kullanıcılar", description = "Kullanıcı listesi, detay, engelleme ve rol atama")
@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;
    private final AdminDashboardService adminDashboardService;

    @Operation(summary = "Kullanıcılar",
            description = "search (e-posta/ad/soyad), role, status, registeredFrom/registeredTo (yyyy-MM-dd) isteğe bağlı. "
                    + "Sıralama: createdAt (varsayılan, yeni önce), email, firstName, lastName, lastLoginAt.")
    @GetMapping
    public PageResponse<UserResponse> list(@ParameterObject AdminUserFilter filter, @ParameterObject Pageable pageable) {
        return adminUserService.list(filter, pageable);
    }

    /** /{id}'den önce eşleşir: Spring sabit yolu değişkenli yola tercih eder. */
    @Operation(summary = "Aylık kayıt grafiği",
            description = "Son N ay (bu ay dahil, eskiden yeniye; varsayılan 12, en fazla 24). Kayıt olmayan aylar 0.")
    @GetMapping("/registrations")
    public List<MonthlyCountResponse> registrations(
            @RequestParam(required = false)
            @Min(value = 1, message = "Ay sayısı en az 1 olmalı")
            @Max(value = AdminDashboardService.MAX_MONTHS, message = "Ay sayısı en fazla 24 olabilir") Integer months) {
        return adminDashboardService.registrations(months);
    }

    @Operation(summary = "Kullanıcı detayı", description = "Finansal veri içermez.")
    @GetMapping("/{id}")
    public UserResponse get(@PathVariable Long id) {
        return adminUserService.get(id);
    }

    @Operation(summary = "Engelle / engeli kaldır",
            description = "status: ACTIVE veya BANNED. Kendi hesabı → 422 ADMIN_CANNOT_CHANGE_OWN_STATUS; son aktif "
                    + "admin → 422 LAST_ADMIN; kapatılmış hesap → 409 USER_ACCOUNT_CLOSED. Engellenen kullanıcının "
                    + "oturumları hemen düşer.")
    @PatchMapping("/{id}/status")
    public UserResponse changeStatus(@AuthenticationPrincipal CurrentUser admin, @PathVariable Long id,
                                     @Valid @RequestBody UpdateUserStatusRequest request) {
        return adminUserService.changeStatus(admin.id(), id, request.status());
    }

    @Operation(summary = "Rol değiştir",
            description = "USER ↔ ADMIN. Son aktif admin'in rolü kaldırılamaz (422 LAST_ADMIN). Yeni rol kullanıcının "
                    + "bir sonraki token yenilemesinde (en geç 15 dk) geçerli olur.")
    @PatchMapping("/{id}/role")
    public UserResponse changeRole(@AuthenticationPrincipal CurrentUser admin, @PathVariable Long id,
                                   @Valid @RequestBody UpdateUserRoleRequest request) {
        return adminUserService.changeRole(admin.id(), id, request.role());
    }
}
