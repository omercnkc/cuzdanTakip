package com.cuzdan.budget.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.budget.entity.TransactionType;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CategoryRequestValidationTest {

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

    private Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(Collectors.toSet());
    }

    @Test
    void gecerliIstekHataVermez() {
        assertThat(invalidFields(new CategoryCreateRequest("Kahve", TransactionType.EXPENSE, "bi-cup-hot", "#FF8800")))
                .isEmpty();
        assertThat(invalidFields(new CategoryUpdateRequest("Kahve", "bi-cup", "#ff8800"))).isEmpty();
    }

    @Test
    void zorunluAlanlarBosOlamaz() {
        assertThat(invalidFields(new CategoryCreateRequest("  ", null, "", null)))
                .containsExactlyInAnyOrder("name", "type", "icon", "color");
    }

    @Test
    void ad50KarakteriGecemez() {
        assertThat(invalidFields(new CategoryUpdateRequest("a".repeat(51), "bi-cup", "#000000"))).containsExactly("name");
        assertThat(invalidFields(new CategoryUpdateRequest("a".repeat(50), "bi-cup", "#000000"))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"cart", "bi-", "bi-Cart", "bi-cart-", "bi cart", "bi-cart\" onerror=\"x", "fa-cart"})
    void gecersizIkonReddedilir(String icon) {
        assertThat(invalidFields(new CategoryUpdateRequest("Kahve", icon, "#000000"))).containsExactly("icon");
    }

    @ParameterizedTest
    @ValueSource(strings = {"red", "#FFF", "#GGGGGG", "FF8800", "#FF88001"})
    void gecersizRenkReddedilir(String color) {
        assertThat(invalidFields(new CategoryUpdateRequest("Kahve", "bi-cup", color))).containsExactly("color");
    }
}
