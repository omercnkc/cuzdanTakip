package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.request.BillFilter;
import com.cuzdan.budget.dto.request.BillPayRequest;
import com.cuzdan.budget.dto.request.BillRequest;
import com.cuzdan.budget.dto.response.BillPayResponse;
import com.cuzdan.budget.dto.response.BillResponse;
import com.cuzdan.budget.service.BillService;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.common.web.PageResponse;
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

/** Vadeli faturalar. Kimlik token'dan gelir; başkasının faturasına erişim 404 döner. */
@Tag(name = "Faturalar", description = "Son ödeme tarihli faturalar (elektrik, su, internet, kredi kartı...)")
@RestController
@RequestMapping("/api/bills")
@RequiredArgsConstructor
public class BillController {

    private final BillService billService;

    @Operation(summary = "Fatura listesi",
            description = "status (PENDING / OVERDUE / PAID) ve son ödeme tarihi aralığı isteğe bağlı; aralık en fazla "
                    + "2 yıl. Sayfalama: page, size (varsayılan 20, en fazla 100). Sıralama: "
                    + "sort=dueDate|amount|paidDate|createdAt[,asc|desc] (varsayılan dueDate,asc).")
    @GetMapping
    public PageResponse<BillResponse> list(@AuthenticationPrincipal CurrentUser currentUser,
                                           @Valid @ParameterObject BillFilter filter,
                                           @ParameterObject Pageable pageable) {
        return billService.list(currentUser.id(), filter, pageable);
    }

    @Operation(summary = "Fatura detayı")
    @GetMapping("/{id}")
    public BillResponse get(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        return billService.get(currentUser.id(), id);
    }

    @Operation(summary = "Fatura ekle",
            description = "Son ödeme tarihi geçmişse OVERDUE, değilse PENDING başlar. Kategori GİDER tipinde ve "
                    + "aktif olmalı (422).")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BillResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                               @Valid @RequestBody BillRequest request) {
        return billService.create(currentUser.id(), request);
    }

    @Operation(summary = "Fatura güncelle",
            description = "Yalnızca ödenmemiş fatura (ödenmişse 409 BILL_ALREADY_PAID). Durum yeni son ödeme "
                    + "tarihine göre PENDING / OVERDUE olur.")
    @PutMapping("/{id}")
    public BillResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                               @Valid @RequestBody BillRequest request) {
        return billService.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Fatura öde",
            description = "Gövde boş olabilir (bugün, fatura tutarı kadar). Gider kaydı (source = BILL) oluşur; "
                    + "MONTHLY ise sonraki ayın faturası aynı son ödeme gününe göre açılır. Tekrar ödeme 409.")
    @PostMapping("/{id}/pay")
    public BillPayResponse pay(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                               @Valid @RequestBody(required = false) BillPayRequest request) {
        return billService.pay(currentUser.id(), id, request != null ? request : BillPayRequest.EMPTY);
    }

    @Operation(summary = "Fatura sil", description = "Ödemeyle oluşmuş gider kaydı kalır.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        billService.delete(currentUser.id(), id);
    }
}
