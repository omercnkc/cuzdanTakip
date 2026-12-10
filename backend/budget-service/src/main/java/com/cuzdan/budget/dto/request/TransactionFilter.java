package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.TransactionSource;
import com.cuzdan.budget.entity.TransactionType;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * GET /api/transactions query parametreleri (plan §8.2). Hepsi isteğe bağlı; boş olanlar sorguya eklenmez.
 * Alanlar arası kurallar (başlangıç ≤ bitiş, en fazla 2 yıl, min ≤ max) TransactionService'te kontrol edilir.
 *
 * @param categoryIds {@code categoryIds=4,5} ya da {@code categoryIds=4&categoryIds=5}
 * @param startDate   dahil, yyyy-MM-dd
 * @param endDate     dahil, yyyy-MM-dd
 * @param q           açıklamada geçen metin (büyük/küçük harf duyarsız)
 */
public record TransactionFilter(
        TransactionType type,

        @Size(max = 50, message = "En fazla 50 kategori seçilebilir")
        List<@Positive(message = "Geçersiz kategori") Long> categoryIds,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate startDate,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate endDate,

        @DecimalMin(value = "0", message = "En düşük tutar negatif olamaz")
        @Digits(integer = 13, fraction = 2, message = "Geçersiz tutar")
        BigDecimal minAmount,

        @DecimalMin(value = "0", message = "En yüksek tutar negatif olamaz")
        @Digits(integer = 13, fraction = 2, message = "Geçersiz tutar")
        BigDecimal maxAmount,

        PaymentMethod paymentMethod,

        TransactionSource source,

        @Size(max = 100, message = "Arama metni en fazla 100 karakter olabilir")
        String q) {
}
