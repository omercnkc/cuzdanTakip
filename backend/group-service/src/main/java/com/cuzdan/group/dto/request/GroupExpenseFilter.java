package com.cuzdan.group.dto.request;

import com.cuzdan.group.entity.ExpenseCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * GET /api/groups/{id}/expenses query parametreleri (plan §8.3). Hepsi isteğe bağlı; boş olanlar sorguya eklenmez.
 * Alanlar arası kurallar (başlangıç ≤ bitiş, min ≤ max) GroupExpenseService'te kontrol edilir.
 *
 * @param paidBy        ödeyen kullanıcı
 * @param participantId payı olan kullanıcı ("benim katıldıklarım")
 * @param q             açıklamada geçen metin (büyük/küçük harf duyarsız)
 */
public record GroupExpenseFilter(
        Long paidBy,

        Long participantId,

        ExpenseCategory category,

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

        @Size(max = 100, message = "Arama metni en fazla 100 karakter olabilir")
        String q) {
}
