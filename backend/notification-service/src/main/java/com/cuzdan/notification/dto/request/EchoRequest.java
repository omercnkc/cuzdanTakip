package com.cuzdan.notification.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Yalnızca doğrulama hatası formatını denemek için (Faz 0). */
public record EchoRequest(
        @NotBlank(message = "Mesaj boş olamaz")
        @Size(max = 50, message = "Mesaj en fazla 50 karakter olabilir")
        String message,

        @Positive(message = "Tutar 0'dan büyük olmalıdır")
        BigDecimal amount) {
}
