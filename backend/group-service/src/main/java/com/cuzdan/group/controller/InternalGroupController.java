package com.cuzdan.group.controller;

import com.cuzdan.group.dto.response.BalanceSummaryResponse;
import com.cuzdan.group.dto.response.GroupStatsResponse;
import com.cuzdan.group.service.GroupSummaryService;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Servisler arası uç noktalar (plan §5.1 S3, S7, S8). {@code /internal/**} common-lib'de X-Internal-Api-Key ile
 * korunur; gateway bu yolları dışarıya hiç açmaz (404). Swagger'da gösterilmez.
 */
@Hidden
@RestController
@RequiredArgsConstructor
public class InternalGroupController {

    private final GroupSummaryService summaryService;

    /** S3 (budget dashboard kartı) ve S8 (auth hesap kapatma kontrolü). */
    @GetMapping("/internal/groups/users/{userId}/balance-summary")
    public BalanceSummaryResponse balanceSummary(@PathVariable Long userId) {
        return summaryService.balanceSummary(userId);
    }

    /** S7 (admin paneli). */
    @GetMapping("/internal/stats")
    public GroupStatsResponse stats() {
        return summaryService.stats();
    }
}
