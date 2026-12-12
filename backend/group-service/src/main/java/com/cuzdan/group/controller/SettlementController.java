package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.common.web.PageResponse;
import com.cuzdan.group.dto.request.SettlementRequest;
import com.cuzdan.group.dto.response.SettlementResponse;
import com.cuzdan.group.entity.SettlementStatus;
import com.cuzdan.group.service.SettlementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Borç kapatma (plan §8.3). */
@Tag(name = "Ödemeler", description = "Borçlu ödeme bildirir, alacaklı onaylar veya reddeder")
@RestController
@RequestMapping("/api/groups/{groupId}/settlements")
@RequiredArgsConstructor
public class SettlementController {

    private final SettlementService settlementService;

    @Operation(summary = "Ödeme geçmişi", description = "status=PENDING|CONFIRMED|REJECTED (boşsa hepsi). Sayfalama: "
            + "page, size (varsayılan 20), sort=createdAt|amount[,asc|desc]; varsayılan en yeni önce.")
    @GetMapping
    public PageResponse<SettlementResponse> list(@AuthenticationPrincipal CurrentUser currentUser,
                                                 @PathVariable Long groupId,
                                                 @RequestParam(required = false) SettlementStatus status,
                                                 @ParameterObject Pageable pageable) {
        return settlementService.list(groupId, currentUser.id(), status, pageable);
    }

    @Operation(summary = "Ödedim", description = "Yalnızca borçlu, alacağı olan bir üyeye bildirir. Tutar, onay "
            + "bekleyenler düşüldükten sonra kalan borcu ve alıcının kalan alacağını aşamaz (422 "
            + "SETTLEMENT_EXCEEDS_DEBT). Alacaklı onaylayana kadar bakiye değişmez.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SettlementResponse create(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                     @Valid @RequestBody SettlementRequest request) {
        return settlementService.create(groupId, currentUser.id(), request);
    }

    @Operation(summary = "Onayla", description = "Yalnızca alacaklı (OWNER dahil başkası değil). Bakiyeye girer.")
    @PostMapping("/{settlementId}/confirm")
    public SettlementResponse confirm(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                      @PathVariable Long settlementId) {
        return settlementService.confirm(groupId, settlementId, currentUser.id());
    }

    @Operation(summary = "Reddet", description = "Yalnızca alacaklı. Bakiye değişmez.")
    @PostMapping("/{settlementId}/reject")
    public SettlementResponse reject(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long groupId,
                                     @PathVariable Long settlementId) {
        return settlementService.reject(groupId, settlementId, currentUser.id());
    }
}
