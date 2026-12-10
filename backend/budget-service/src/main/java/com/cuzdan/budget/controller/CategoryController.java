package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.request.CategoryCreateRequest;
import com.cuzdan.budget.dto.request.CategoryUpdateRequest;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.dto.response.CategoryResponse;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.service.CategoryService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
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

/** Kullanıcının kategorileri. Kimlik token'dan gelir; başkasının kategorisine erişim 404 döner. */
@Tag(name = "Kategoriler", description = "Sistem kategorileri (salt okunur) + kullanıcının kendi kategorileri")
@RestController
@RequestMapping("/api/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final CategoryService categoryService;

    @Operation(summary = "Kategorilerim",
            description = "Önce sistem kategorileri, sonra kullanıcının kendi kategorileri; ada göre sıralı. "
                    + "type verilmezse iki tip de döner. Pasif (silinmiş ama kullanılan) kategoriler "
                    + "yalnızca includeInactive=true ile gelir.")
    @GetMapping
    public List<CategoryResponse> list(@AuthenticationPrincipal CurrentUser currentUser,
                                       @RequestParam(required = false) TransactionType type,
                                       @RequestParam(defaultValue = "false") boolean includeInactive) {
        return categoryService.list(currentUser.id(), type, includeInactive);
    }

    @Operation(summary = "Kategori ekle",
            description = "Aynı tipte aynı adlı kategori varsa 409 CATEGORY_NAME_EXISTS. "
                    + "Kullanıcının aynı adlı pasif kategorisi varsa o yeniden aktifleştirilir.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                                   @Valid @RequestBody CategoryCreateRequest request) {
        return categoryService.create(currentUser.id(), request);
    }

    @Operation(summary = "Kategori düzenle",
            description = "Yalnızca kendi kategorin. Sistem kategorisi → 403 SYSTEM_CATEGORY_READ_ONLY. Tip değiştirilemez.")
    @PutMapping("/{id}")
    public CategoryResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                   @Valid @RequestBody CategoryUpdateRequest request) {
        return categoryService.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Kategori sil",
            description = "İşlemlerde kullanılıyorsa pasifleştirilir (result=DEACTIVATED), değilse silinir (result=DELETED).")
    @DeleteMapping("/{id}")
    public CategoryDeleteResponse delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        return categoryService.delete(currentUser.id(), id);
    }
}
