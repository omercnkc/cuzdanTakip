package com.cuzdan.budget.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * PUT /api/budgets/{id}. Kategori ve ay değişmez: başka ay ya da kategori için yeni bütçe eklenir.
 *
 * @param alertThreshold boşsa 80
 */
public record BudgetUpdateRequest(
        @NotNull(message = "Limit girilmeli")
        @DecimalMin(value = "0.01", message = "Limit 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Limit en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı")
        BigDecimal limitAmount,

        @Min(value = 1, message = "Uyarı eşiği 1 ile 100 arasında olmalı")
        @Max(value = 100, message = "Uyarı eşiği 1 ile 100 arasında olmalı")
        Integer alertThreshold) {

    public int alertThresholdOrDefault() {
        return alertThreshold != null ? alertThreshold : BudgetCreateRequest.DEFAULT_ALERT_THRESHOLD;
    }
}
