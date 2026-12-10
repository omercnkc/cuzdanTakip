package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.request.TransactionFilter;
import com.cuzdan.budget.dto.request.TransactionRequest;
import com.cuzdan.budget.dto.response.TransactionListResponse;
import com.cuzdan.budget.dto.response.TransactionResponse;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import com.cuzdan.budget.service.TransactionService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Gelir ve gider kayıtları. Kimlik token'dan gelir; başkasının kaydına erişim 404 döner. */
@Tag(name = "İşlemler", description = "Gelir ve gider kayıtları")
@RestController
@RequestMapping("/api/transactions")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionService transactionService;

    @Operation(summary = "İşlem listesi",
            description = "Filtreler isteğe bağlı. Sayfalama: page (0'dan), size (varsayılan 20, en fazla 100). "
                    + "Sıralama: sort=transactionDate|amount|createdAt[,asc|desc] (varsayılan transactionDate,desc). "
                    + "Başlangıç ve bitiş birlikte verilirse aralık en fazla 2 yıl olabilir. "
                    + "totals filtreye uyan TÜM kayıtların toplamlarıdır.")
    @GetMapping
    public TransactionListResponse list(@AuthenticationPrincipal CurrentUser currentUser,
                                        @Valid @ParameterObject TransactionFilter filter,
                                        @ParameterObject Pageable pageable) {
        return transactionService.list(currentUser.id(), filter, pageable);
    }

    @Operation(summary = "İşlem detayı")
    @GetMapping("/{id}")
    public TransactionResponse get(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        return transactionService.get(currentUser.id(), id);
    }

    @Operation(summary = "İşlem ekle",
            description = "Kategori işlemle aynı tipte ve aktif olmalı (422 CATEGORY_TYPE_MISMATCH / CATEGORY_INACTIVE). "
                    + "Kaynak her zaman MANUAL.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                                      @Valid @RequestBody TransactionRequest request) {
        return transactionService.create(currentUser.id(), request);
    }

    @Operation(summary = "İşlem düzenle",
            description = "Abonelik ve grup kaynaklı kayıtlar düzenlenemez (409 TRANSACTION_NOT_EDITABLE).")
    @PutMapping("/{id}")
    public TransactionResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                      @Valid @RequestBody TransactionRequest request) {
        return transactionService.update(currentUser.id(), id, request);
    }

    @Operation(summary = "İşlem sil",
            description = "Soft delete. Abonelik ve grup kaynaklı kayıtlar silinemez (409 TRANSACTION_NOT_EDITABLE).")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        transactionService.delete(currentUser.id(), id);
    }
}
