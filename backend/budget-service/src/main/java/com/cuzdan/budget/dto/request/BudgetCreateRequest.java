package com.cuzdan.budget.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * POST /api/budgets.
 *
 * @param categoryId     boş = o ayın toplam bütçesi; dolu = GİDER kategorisi bütçesi
 * @param period         ay, "2026-12" biçiminde
 * @param alertThreshold boşsa 80; harcama limitin bu yüzdesine ulaşınca uyarı (3.6), %100 ayrıca uyarılır
 */
public record BudgetCreateRequest(
        @Positive(message = "Geçersiz kategori")
        Long categoryId,

        @NotNull(message = "Ay seçilmeli")
        YearMonth period,

        @NotNull(message = "Limit girilmeli")
        @DecimalMin(value = "0.01", message = "Limit 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Limit en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı")
        BigDecimal limitAmount,

        @Min(value = 1, message = "Uyarı eşiği 1 ile 100 arasında olmalı")
        @Max(value = 100, message = "Uyarı eşiği 1 ile 100 arasında olmalı")
        Integer alertThreshold) {

    public static final int DEFAULT_ALERT_THRESHOLD = 80;

    public int alertThresholdOrDefault() {
        return alertThreshold != null ? alertThreshold : DEFAULT_ALERT_THRESHOLD;
    }
}
