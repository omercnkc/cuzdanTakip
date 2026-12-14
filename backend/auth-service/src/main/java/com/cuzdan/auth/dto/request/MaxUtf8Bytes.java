package com.cuzdan.auth.dto.request;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

/**
 * Metnin UTF-8 karşılığı en fazla {@link #value()} byte olabilir. @Size karakter sayar; BCrypt ise byte sayar ve
 * 72 byte'ı aşan şifrede hata fırlatır (Spring Security 7). "ş", "ğ" gibi harfler 2 byte olduğu için 72 karakter
 * sınırı tek başına yetmez: 41 karakterlik Türkçe bir şifre 81 byte tutup kayıtta 500 hatasına yol açıyordu.
 * null geçerli sayılır (boşluk kontrolü @NotBlank'in işi).
 */
@Documented
@Constraint(validatedBy = MaxUtf8Bytes.Validator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface MaxUtf8Bytes {

    int value();

    String message();

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<MaxUtf8Bytes, String> {

        private int max;

        @Override
        public void initialize(MaxUtf8Bytes annotation) {
            this.max = annotation.value();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            return value == null || value.getBytes(StandardCharsets.UTF_8).length <= max;
        }
    }
}
