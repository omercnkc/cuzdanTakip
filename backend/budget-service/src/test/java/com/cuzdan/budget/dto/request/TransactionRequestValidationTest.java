package com.cuzdan.budget.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.TransactionType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TransactionRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    private Set<String> invalidFields(TransactionRequest request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    private static TransactionRequest withAmount(String amount) {
        return new TransactionRequest(TransactionType.EXPENSE, 4L, new BigDecimal(amount), LocalDate.of(2026, 12, 5),
                "Market", PaymentMethod.CARD);
    }

    @Test
    void gecerliIstekHataVermez() {
        assertThat(invalidFields(withAmount("845.50"))).isEmpty();
        // Ödeme yöntemi ve açıklama isteğe bağlı
        assertThat(invalidFields(new TransactionRequest(TransactionType.INCOME, 1L, BigDecimal.TEN,
                LocalDate.of(2026, 12, 1), null, null))).isEmpty();
    }

    @Test
    void zorunluAlanlar() {
        assertThat(invalidFields(new TransactionRequest(null, null, null, null, null, null)))
                .containsExactlyInAnyOrder("type", "categoryId", "amount", "transactionDate");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-5", "0.001", "10.555", "12345678901234"})
    void gecersizTutarReddedilir(String amount) {
        assertThat(invalidFields(withAmount(amount))).containsExactly("amount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "1", "845.5", "9999999999999.99"})
    void sinirdakiGecerliTutarlar(String amount) {
        assertThat(invalidFields(withAmount(amount))).isEmpty();
    }

    @Test
    void aciklama255KarakteriGecemez() {
        TransactionRequest tooLong = new TransactionRequest(TransactionType.EXPENSE, 4L, BigDecimal.ONE,
                LocalDate.of(2026, 12, 5), "a".repeat(256), null);
        assertThat(invalidFields(tooLong)).containsExactly("description");
    }

    @Test
    void negatifKategoriIdReddedilir() {
        TransactionRequest request = new TransactionRequest(TransactionType.EXPENSE, -1L, BigDecimal.ONE,
                LocalDate.of(2026, 12, 5), null, null);
        assertThat(invalidFields(request)).containsExactly("categoryId");
    }
}
