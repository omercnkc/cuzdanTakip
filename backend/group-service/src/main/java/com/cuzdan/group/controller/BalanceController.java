package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.response.MemberBalanceResponse;
import com.cuzdan.group.dto.response.TransferResponse;
import com.cuzdan.group.service.GroupBalanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Grup bakiyeleri (plan §8.3). */
@Tag(name = "Bakiyeler", description = "Net bakiyeler ve sadeleştirilmiş borçlar")
@RestController
@RequestMapping("/api/groups/{groupId}/balances")
@RequiredArgsConstructor
public class BalanceController {

    private final GroupBalanceService balanceService;

    @Operation(summary = "Net bakiyeler", description = "Pozitif: alacaklı, negatif: borçlu; toplam her zaman 0. "
            + "Önce en büyük alacaklı. Arşivli grupta da okunur.")
    @GetMapping
    public List<MemberBalanceResponse> balances(@AuthenticationPrincipal CurrentUser currentUser,
                                                @PathVariable Long groupId) {
        return balanceService.balances(groupId, currentUser.id());
    }

    @Operation(summary = "Kim kime ne kadar ödemeli", description = "Borç sadeleştirme: en fazla (n − 1) ödeme. "
            + "Herkes ödeşmişse boş liste.")
    @GetMapping("/simplified")
    public List<TransferResponse> simplified(@AuthenticationPrincipal CurrentUser currentUser,
                                             @PathVariable Long groupId) {
        return balanceService.simplified(groupId, currentUser.id());
    }
}
