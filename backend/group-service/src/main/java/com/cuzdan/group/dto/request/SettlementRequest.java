package com.cuzdan.group.dto.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** POST /api/groups/{id}/settlements: borçlu "ödedim" der (plan §8.3). Ödeyen her zaman isteği yapan kişidir. */
public record SettlementRequest(
        @NotNull(message = "Ödeme yapılan kişi zorunlu")
        Long toUserId,

        @NotNull(message = "Tutar zorunlu")
        @DecimalMin(value = "0.01", message = "Tutar 0'dan büyük olmalı")
        @Digits(integer = 13, fraction = 2, message = "Tutar en fazla 13 basamak ve 2 ondalık olabilir")
        BigDecimal amount,

        @Size(max = 255, message = "Not en fazla 255 karakter olabilir")
        String note) {
}
