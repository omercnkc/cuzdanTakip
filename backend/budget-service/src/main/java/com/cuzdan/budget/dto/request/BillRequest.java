package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.BillRecurrence;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * POST /api/bills ve PUT /api/bills/{id}. Durum istekte yok: ödenmemiş faturanın durumu son ödeme
 * tarihinden türetilir (geçmişse OVERDUE), PAID yalnızca POST /pay ile olur.
 *
 * @param dueDate    son ödeme tarihi; günü MONTHLY faturada sonraki ayların çapasıdır (31 → 28/29 Şub → 31 Mar)
 * @param recurrence boşsa NONE
 */
public record BillRequest(
        @NotBlank(message = "Fatura adı girilmeli")
        @Size(max = 100, message = "Fatura adı en fazla 100 karakter olabilir")
        String name,

        @NotNull(message = "Kategori seçilmeli")
        @Positive(message = "Geçersiz kategori")
        Long categoryId,

        @NotNull(message = "Tutar girilmeli")
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Tutar en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı")
        BigDecimal amount,

        @NotNull(message = "Son ödeme tarihi seçilmeli")
        LocalDate dueDate,

        BillRecurrence recurrence) {

    public BillRecurrence recurrenceOrDefault() {
        return recurrence != null ? recurrence : BillRecurrence.NONE;
    }
}
