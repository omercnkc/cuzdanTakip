package com.cuzdan.group.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.group.dto.response.MySummaryResponse;
import com.cuzdan.group.service.GroupSummaryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gruplarım özeti. Yol {@code /api/groups/me/summary}, {@code /api/groups/{id}} ile çakışmaz: Spring sabit
 * parçaları değişkenlerden önce eşler ve iki yolun parça sayısı da farklıdır.
 */
@Tag(name = "Gruplar")
@RestController
@RequiredArgsConstructor
public class GroupSummaryController {

    private final GroupSummaryService summaryService;

    @Operation(summary = "Gruplarımın özeti", description = "Toplam borç / alacak (gruplar arası birbirinden "
            + "düşülmez), bakiyesi sıfır olmayan gruplar ve kişi bazlı döküm (pozitif: bana borçlu).")
    @GetMapping("/api/groups/me/summary")
    public MySummaryResponse mySummary(@AuthenticationPrincipal CurrentUser currentUser) {
        return summaryService.mySummary(currentUser.id());
    }
}
