package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * POST /api/transactions ve PUT /api/transactions/{id}. Kaynak (source) istekte yok: API'den gelen
 * kayıt her zaman MANUAL'dır. Para birimi MVP'de TRY (plan K3).
 *
 * @param amount en az 0,01; en fazla 13 tam + 2 ondalık hane (DECIMAL(15,2)). 3 ondalık hane
 *               yuvarlanmaz, reddedilir: kullanıcının girdiği tutar sessizce değişmesin.
 */
public record TransactionRequest(
        @NotNull(message = "İşlem tipi seçilmeli")
        TransactionType type,

        @NotNull(message = "Kategori seçilmeli")
        @Positive(message = "Geçersiz kategori")
        Long categoryId,

        @NotNull(message = "Tutar girilmeli")
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Tutar en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı")
        BigDecimal amount,

        @NotNull(message = "Tarih seçilmeli")
        LocalDate transactionDate,

        @Size(max = 255, message = "Açıklama en fazla 255 karakter olabilir")
        String description,

        PaymentMethod paymentMethod) {
}
