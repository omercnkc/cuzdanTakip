package com.cuzdan.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.validation.FieldError;

class GlobalExceptionHandlerValidationTest {

    @Test
    void tipDonusumuHatasindaTeknikMesajGizlenir() {
        // ?type=FOO → Spring'in binding hatası (bindingFailure = true)
        FieldError conversion = new FieldError("transactionFilter", "type", "FOO", true,
                new String[] {"typeMismatch"}, null,
                "Failed to convert value of type 'java.lang.String' to required type 'com.cuzdan.budget.entity.TransactionType'");

        assertThat(GlobalExceptionHandler.messageOf(conversion)).isEqualTo("Geçersiz değer");
    }

    @Test
    void dogrulamaMesajiAynenKalir() {
        FieldError validation = new FieldError("transactionFilter", "minAmount", -5, false,
                new String[] {"DecimalMin"}, null, "En düşük tutar negatif olamaz");

        assertThat(GlobalExceptionHandler.messageOf(validation)).isEqualTo("En düşük tutar negatif olamaz");
    }
}
