package com.cuzdan.auth.dto.request;

/**
 * Şifre kuralları (plan §6.1) tek yerde: kayıt ve şifre değiştirme aynı kuralları kullanır.
 * Üst sınır 72: BCrypt 72 byte'tan sonrasını sessizce yok sayar; daha uzun şifre sahte güven verir.
 */
final class PasswordRules {

    static final int MIN_LENGTH = 8;
    static final int MAX_LENGTH = 72;
    /** En az bir harf (Türkçe karakterler dahil, \p{L}) ve en az bir rakam. */
    static final String PATTERN = "^(?=.*\\p{L})(?=.*\\d).*$";

    static final String SIZE_MESSAGE = "Şifre 8 ile 72 karakter arasında olmalıdır";
    static final String PATTERN_MESSAGE = "Şifre en az bir harf ve bir rakam içermelidir";

    private PasswordRules() {
    }
}
