package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.request.BudgetCreateRequest;
import com.cuzdan.budget.dto.request.BudgetUpdateRequest;
import com.cuzdan.budget.dto.response.BudgetCopyResponse;
import com.cuzdan.budget.dto.response.BudgetResponse;
import com.cuzdan.budget.dto.response.BudgetStatusResponse;
import com.cuzdan.budget.service.BudgetService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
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

/** Aylık bütçe limitleri. Ay parametreleri "2026-12" biçimindedir; verilmezse içinde bulunulan ay. */
@Tag(name = "Bütçeler", description = "Aylık toplam ve kategori bütçeleri")
@RestController
@RequestMapping("/api/budgets")
@RequiredArgsConstructor
public class BudgetController {

    private final BudgetService budgetService;

    @Operation(summary = "Ayın bütçeleri", description = "Önce toplam bütçe (category null), sonra kategori adına göre.")
    @GetMapping
    public List<BudgetResponse> list(@AuthenticationPrincipal CurrentUser currentUser,
                                     @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
        return budgetService.list(currentUser.id(), period);
    }

    @Operation(summary = "Bütçe durumu",
            description = "Limit / harcanan / kalan / yüzde ve renk seviyesi (NORMAL < eşik ≤ WARNING ≤ limit < EXCEEDED). "
                    + "Harcanan o ayın tüm giderleridir (elle, abonelik, fatura, grup).")
    @GetMapping("/status")
    public List<BudgetStatusResponse> status(@AuthenticationPrincipal CurrentUser currentUser,
                                             @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth period) {
        return budgetService.status(currentUser.id(), period);
    }

    @Operation(summary = "Bütçe ekle",
            description = "categoryId boş = toplam bütçe. Aynı ay ve kategori için ikinci bütçe 409 BUDGET_ALREADY_EXISTS. "
                    + "Kategori GİDER tipinde ve aktif olmalı (422).")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BudgetResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                                 @Valid @RequestBody BudgetCreateRequest request) {
        return budgetService.create(currentUser.id(), request);
    }

    @Operation(summary = "Geçen ayı kopyala",
            description = "from (varsayılan: to'dan önceki ay) bütçelerini to'ya (varsayılan: bu ay) kopyalar. Hedefte "
                    + "zaten olan ve kategorisi pasifleşmiş bütçeler atlanır; tekrar çalıştırmak güvenlidir.")
    @PostMapping("/copy")
    public BudgetCopyResponse copy(@AuthenticationPrincipal CurrentUser currentUser,
                                   @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth from,
                                   @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth to) {
        return budgetService.copy(currentUser.id(), from, to);
    }

    @Operation(summary = "Bütçe güncelle", description = "Yalnızca limit ve uyarı eşiği; kategori ve ay değişmez.")
    @PutMapping("/{id}")
    public BudgetResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                 @Valid @RequestBody BudgetUpdateRequest request) {
        return budgetService.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Bütçe sil")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        budgetService.delete(currentUser.id(), id);
    }
}
