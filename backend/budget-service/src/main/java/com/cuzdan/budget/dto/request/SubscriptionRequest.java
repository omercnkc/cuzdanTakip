package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.BillingCycle;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * POST /api/subscriptions ve PUT /api/subscriptions/{id}. Durum istekte yok: yeni abonelik ACTIVE başlar,
 * durum yalnızca PATCH /status ile değişir. Para birimi MVP'de TRY (plan K3).
 *
 * @param startDate          ödeme gününün çapası (31 Oca → 28 Şub → 31 Mar). Geçmiş bir tarih olabilir; geçmiş
 *                           dönemler geriye dönük gider yazılmaz, ilk ödeme bugün ya da sonraki dönem günüdür
 * @param endDate            boş = süresiz; geçince job aboneliği iptal eder (3.8)
 * @param reminderDaysBefore boşsa 3 (DB varsayılanı ile aynı)
 * @param autoCreateExpense  boşsa true; false ise yalnızca hatırlatma yapılır, gider kaydı oluşturulmaz
 */
public record SubscriptionRequest(
        @NotBlank(message = "Abonelik adı girilmeli")
        @Size(max = 100, message = "Abonelik adı en fazla 100 karakter olabilir")
        String name,

        @NotNull(message = "Kategori seçilmeli")
        @Positive(message = "Geçersiz kategori")
        Long categoryId,

        @NotNull(message = "Tutar girilmeli")
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Tutar en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı")
        BigDecimal amount,

        @NotNull(message = "Ödeme periyodu seçilmeli")
        BillingCycle billingCycle,

        @NotNull(message = "Başlangıç tarihi seçilmeli")
        LocalDate startDate,

        LocalDate endDate,

        @Min(value = 0, message = "Hatırlatma günü 0 ile 30 arasında olmalı")
        @Max(value = 30, message = "Hatırlatma günü 0 ile 30 arasında olmalı")
        Integer reminderDaysBefore,

        Boolean autoCreateExpense) {

    public static final int DEFAULT_REMINDER_DAYS = 3;

    public int reminderDaysOrDefault() {
        return reminderDaysBefore != null ? reminderDaysBefore : DEFAULT_REMINDER_DAYS;
    }

    public boolean autoCreateExpenseOrDefault() {
        return autoCreateExpense == null || autoCreateExpense;
    }
}
