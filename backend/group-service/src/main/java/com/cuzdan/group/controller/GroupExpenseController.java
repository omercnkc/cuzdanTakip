package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.common.web.PageResponse;
import com.cuzdan.group.dto.request.GroupExpenseFilter;
import com.cuzdan.group.dto.request.GroupExpenseRequest;
import com.cuzdan.group.dto.response.GroupExpenseResponse;
import com.cuzdan.group.dto.response.GroupExpenseSummaryResponse;
import com.cuzdan.group.service.GroupExpenseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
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

/** Grup harcamaları (plan §8.3). */
@Tag(name = "Grup harcamaları", description = "Ortak harcamalar ve payları")
@RestController
@RequestMapping("/api/groups/{groupId}/expenses")
@RequiredArgsConstructor
public class GroupExpenseController {

    private final GroupExpenseService expenseService;

    @Operation(summary = "Harcamalar", description = "Filtreler isteğe bağlı: paidBy, participantId, category, "
            + "startDate, endDate (dahil, yyyy-MM-dd), minAmount, maxAmount, q. Sayfalama: page (0'dan), size "
            + "(varsayılan 20, en fazla 100), sort=expenseDate|amount|createdAt[,asc|desc]; varsayılan en yeni önce.")
    @GetMapping
    public PageResponse<GroupExpenseSummaryResponse> list(@AuthenticationPrincipal CurrentUser currentUser,
                                                          @PathVariable Long groupId,
                                                          @Valid @ParameterObject GroupExpenseFilter filter,
                                                          @ParameterObject Pageable pageable) {
        return expenseService.list(groupId, currentUser.id(), filter, pageable);
    }

    @Operation(summary = "Harcama detayı", description = "Paylarla birlikte.")
    @GetMapping("/{expenseId}")
    public GroupExpenseResponse detail(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                       @PathVariable Long expenseId) {
        return expenseService.detail(groupId, expenseId, currentUser.id());
    }

    @Operation(summary = "Harcama ekle", description = "EQUAL → participantIds; EXACT → shares[].amount (toplam = "
            + "tutar); PERCENTAGE → shares[].percent (toplam = 100). Ödeyen ve paylaşanlar aktif üye olmalı. "
            + "Artan kuruş ödeyene eklenir.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GroupExpenseResponse create(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                       @Valid @RequestBody GroupExpenseRequest request) {
        return expenseService.create(groupId, currentUser.id(), request);
    }

    @Operation(summary = "Harcamayı düzenle", description = "Yalnızca ekleyen veya OWNER (403 "
            + "GROUP_EXPENSE_EDIT_FORBIDDEN). Paylar yeniden hesaplanır.")
    @PutMapping("/{expenseId}")
    public GroupExpenseResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                       @PathVariable Long expenseId, @Valid @RequestBody GroupExpenseRequest request) {
        return expenseService.update(groupId, expenseId, currentUser.id(), request);
    }

    @Operation(summary = "Harcamayı sil", description = "Yalnızca ekleyen veya OWNER. Bakiyelerden düşer.")
    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                       @PathVariable Long expenseId) {
        expenseService.delete(groupId, expenseId, currentUser.id());
    }
}
