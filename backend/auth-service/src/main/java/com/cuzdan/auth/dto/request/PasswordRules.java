package com.cuzdan.auth.dto.request;

/**
 * Şifre kuralları (plan §6.1) tek yerde: kayıt ve şifre değiştirme aynı kuralları kullanır.
 * Üst sınır 72: BCrypt en fazla 72 byte işler (Spring Security 7 fazlasında hata fırlatır). Karakter sınırının
 * yanında byte sınırı da vardır: Türkçe harfler UTF-8'de 2 byte'tır ({@link MaxUtf8Bytes}).
 */
final class PasswordRules {

    static final int MIN_LENGTH = 8;
    static final int MAX_LENGTH = 72;
    /** En az bir harf (Türkçe karakterler dahil, \p{L}) ve en az bir rakam. */
    static final String PATTERN = "^(?=.*\\p{L})(?=.*\\d).*$";

    static final String SIZE_MESSAGE = "Şifre 8 ile 72 karakter arasında olmalıdır";
    static final String PATTERN_MESSAGE = "Şifre en az bir harf ve bir rakam içermelidir";
    static final int MAX_BYTES = 72;
    static final String BYTES_MESSAGE = "Şifre çok uzun: ç, ğ, ı, İ, ö, ş, ü gibi harfler iki karakter sayılır (en fazla 72)";

    private PasswordRules() {
    }
}
