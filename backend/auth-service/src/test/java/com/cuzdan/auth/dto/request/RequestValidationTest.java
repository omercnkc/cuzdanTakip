package com.cuzdan.auth.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RequestValidationTest {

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

    private static RegisterRequest register(String email, String password) {
        return new RegisterRequest("Ayşe", "Yılmaz", email, password);
    }

    private Set<String> invalidFields(Object request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getPropertyPath)
                .map(Object::toString)
                .collect(java.util.stream.Collectors.toSet());
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdefg1", "Şifre1234", "parola99"})
    void register_validPasswordsPass(String password) {
        assertThat(invalidFields(register("ayse@example.com", password))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc1", "abcdefgh", "12345678", "        "})
    void register_weakPasswordsFail(String password) {
        assertThat(invalidFields(register("ayse@example.com", password))).containsExactly("password");
    }

    @Test
    void register_turkishPasswordWithinCharsButOverBcryptBytesFails() {
        String password = "ş".repeat(40) + "1"; // 41 karakter ama 81 byte: BCrypt encode() hata fırlatırdı (500)

        var messages = validator.validate(register("ayse@example.com", password)).stream()
                .map(ConstraintViolation::getMessage).toList();

        assertThat(messages).containsExactly(PasswordRules.BYTES_MESSAGE);
    }

    @Test
    void register_turkishPasswordAtExactly72BytesPasses() {
        String password = "ş".repeat(35) + "12"; // 37 karakter, 72 byte

        assertThat(password.getBytes(java.nio.charset.StandardCharsets.UTF_8)).hasSize(72);
        assertThat(invalidFields(register("ayse@example.com", password))).isEmpty();
    }

    @Test
    void changePassword_newPasswordOverBcryptBytesFails() {
        var request = new ChangePasswordRequest("eski-parola1", "ğ".repeat(37) + "1");

        assertThat(invalidFields(request)).containsExactly("newPassword");
    }

    @Test
    void register_passwordLongerThanBcryptLimitFails() {
        assertThat(invalidFields(register("ayse@example.com", "a1".repeat(37)))).containsExactly("password");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ayse", "ayse@", "@example.com", ""})
    void register_invalidEmailFails(String email) {
        assertThat(invalidFields(register(email, "parola99"))).containsExactly("email");
    }

    @Test
    void register_emailWithSurroundingSpacesIsTrimmedAndAccepted() {
        RegisterRequest request = register("  ali@example.com ", "parola99");

        assertThat(request.email()).isEqualTo("ali@example.com");
        assertThat(invalidFields(request)).isEmpty();
    }

    @Test
    void register_blankNamesFail() {
        assertThat(invalidFields(new RegisterRequest(" ", "", "a@b.com", "parola99")))
                .containsExactlyInAnyOrder("firstName", "lastName");
    }

    @Test
    void changePassword_newPasswordFollowsSameRules() {
        assertThat(invalidFields(new ChangePasswordRequest("eski", "kisa1"))).containsExactly("newPassword");
    }

    @Test
    void toString_doesNotLeakPasswords() {
        assertThat(register("a@b.com", "gizli123").toString()).doesNotContain("gizli123");
        assertThat(new LoginRequest("a@b.com", "gizli123").toString()).doesNotContain("gizli123");
        assertThat(new ChangePasswordRequest("eski1234", "yeni1234").toString())
                .doesNotContain("eski1234").doesNotContain("yeni1234");
    }
}
