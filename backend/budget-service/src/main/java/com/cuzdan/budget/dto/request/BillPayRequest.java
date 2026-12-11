package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.PaymentMethod;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * POST /api/bills/{id}/pay. Gövde boş gönderilebilir: "faturayı bugün, tutarı kadar ödedim".
 *
 * @param paidAmount boşsa faturanın tutarı; farklı olabilir (indirim, gecikme faizi)
 * @param paidDate   boşsa bugün (Europe/Istanbul); gelecek tarih olamaz
 */
public record BillPayRequest(
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Tutar en fazla 2 ondalık haneli olmalı ve çok büyük olmamalı")
        BigDecimal paidAmount,

        LocalDate paidDate,

        PaymentMethod paymentMethod) {

    public static final BillPayRequest EMPTY = new BillPayRequest(null, null, null);
}
