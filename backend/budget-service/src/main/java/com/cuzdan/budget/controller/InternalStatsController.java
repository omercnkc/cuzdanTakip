package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.response.BudgetStatsResponse;
import com.cuzdan.budget.service.BudgetStatsService;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Servisler arası istatistik ucu (plan §5.1 S6). {@code /internal/**} common-lib'de X-Internal-Api-Key ile korunur;
 * gateway bu yolu dışarıya açmaz (404). Swagger'da gösterilmez.
 */
@Hidden
@RestController
@RequiredArgsConstructor
public class InternalStatsController {

    private final BudgetStatsService statsService;

    @GetMapping("/internal/stats")
    public BudgetStatsResponse stats() {
        return statsService.stats();
    }
}
