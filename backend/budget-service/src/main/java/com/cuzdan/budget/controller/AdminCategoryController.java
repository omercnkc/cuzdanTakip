package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.request.CategoryCreateRequest;
import com.cuzdan.budget.dto.request.CategoryUpdateRequest;
import com.cuzdan.budget.dto.response.AdminCategoryResponse;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.service.AdminCategoryService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sistem kategorileri (yalnızca ADMIN). Yetki üç katmanda kontrol edilir: gateway (admin-paths),
 * servisin güvenlik zinciri (/api/admin/** → hasRole ADMIN) ve buradaki @PreAuthorize. URL kuralı
 * ileride yanlışlıkla değişse bile controller korumasız kalmaz.
 */
@Tag(name = "Admin – Kategoriler", description = "Tüm kullanıcılara görünen sistem kategorileri")
@RestController
@RequestMapping("/api/admin/categories")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminCategoryController {

    private final AdminCategoryService adminCategoryService;

    @Operation(summary = "Sistem kategorileri", description = "Pasifler dahil. deletable=false olanlar kod tarafından kullanılır.")
    @GetMapping
    public List<AdminCategoryResponse> list(@RequestParam(required = false) TransactionType type) {
        return adminCategoryService.list(type);
    }

    @Operation(summary = "Sistem kategorisi ekle",
            description = "Aynı tipte aynı adlı sistem kategorisi varsa 409; pasifse yeniden aktifleşir. "
                    + "Tüm kullanıcıların kategori önbelleği temizlenir.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AdminCategoryResponse create(@AuthenticationPrincipal CurrentUser admin,
                                        @Valid @RequestBody CategoryCreateRequest request) {
        return adminCategoryService.create(admin.id(), request);
    }

    @Operation(summary = "Sistem kategorisi düzenle", description = "Ad, ikon, renk. Tip değiştirilemez.")
    @PutMapping("/{id}")
    public AdminCategoryResponse update(@AuthenticationPrincipal CurrentUser admin, @PathVariable Long id,
                                        @Valid @RequestBody CategoryUpdateRequest request) {
        return adminCategoryService.update(admin.id(), id, request);
    }

    @Operation(summary = "Sistem kategorisi sil",
            description = "Kod tarafından kullanılan kategori (ör. Grup Harcaması) → 409 SYSTEM_CATEGORY_PROTECTED. "
                    + "Herhangi bir işlemde kullanılıyorsa pasifleştirilir, değilse silinir.")
    @DeleteMapping("/{id}")
    public CategoryDeleteResponse delete(@AuthenticationPrincipal CurrentUser admin, @PathVariable Long id) {
        return adminCategoryService.delete(admin.id(), id);
    }
}
