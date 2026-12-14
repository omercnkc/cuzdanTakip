package com.cuzdan.auth.exception;

import com.cuzdan.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** auth-service'e özel hata kodları (plan §9.3). Ortak kodlar common-lib'deki CommonErrorCode'dadır. */
public enum AuthErrorCode implements ErrorCode {

    USER_EMAIL_EXISTS(HttpStatus.CONFLICT, "Bu e-posta adresiyle kayıtlı bir hesap zaten var"),
    /** E-posta yok ve şifre yanlış durumları bilerek aynı kodu döner (kayıtlı e-postalar sızmasın). */
    AUTH_INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "E-posta veya şifre hatalı"),
    /** Refresh token yok, süresi dolmuş veya daha önce kullanılmış: frontend login'e yönlendirir. */
    AUTH_REFRESH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Oturumun süresi doldu, lütfen tekrar giriş yapın"),
    AUTH_ACCOUNT_LOCKED(HttpStatus.LOCKED, "Çok fazla hatalı deneme yapıldı. {0} dakika sonra tekrar deneyin"),
    /** 401 değil 400: frontend 401'de oturum yenilemeye çalışır; bu bir form hatasıdır. */
    CURRENT_PASSWORD_INVALID(HttpStatus.BAD_REQUEST, "Mevcut şifre hatalı"),
    PASSWORD_SAME_AS_OLD(HttpStatus.BAD_REQUEST, "Yeni şifre mevcut şifreyle aynı olamaz"),
    USER_BANNED(HttpStatus.FORBIDDEN, "Hesabınız engellenmiştir"),
    USER_DEACTIVATED(HttpStatus.FORBIDDEN, "Bu hesap kapatılmıştır"),
    /** Hesap kapatma (S8): group-service'teki aynı adlı kodla aynı anlam; frontend tek mesajla gösterir. */
    GROUP_BALANCE_NOT_ZERO(HttpStatus.UNPROCESSABLE_CONTENT,
            "Gruplardaki bakiyeniz sıfır değil; hesabı kapatmadan önce borç ve alacaklarınızı kapatın"),

    // ---------- admin kullanıcı yönetimi (Faz 7.1) ----------
    ADMIN_CANNOT_CHANGE_OWN_STATUS(HttpStatus.UNPROCESSABLE_CONTENT, "Kendi hesabınızın durumunu değiştiremezsiniz"),
    /** Son aktif admin'in rolü kaldırılamaz ve engellenemez: panel yöneticisiz kalır. */
    LAST_ADMIN(HttpStatus.UNPROCESSABLE_CONTENT, "Sistemde başka aktif yönetici olmadığı için bu işlem yapılamaz"),
    /** Kullanıcının kendi kapattığı hesap (PASSIVE) admin tarafından açılamaz ya da engellenemez. */
    USER_ACCOUNT_CLOSED(HttpStatus.CONFLICT, "Kullanıcı hesabını kapatmış; durumu değiştirilemez"),
    INVALID_SORT_FIELD(HttpStatus.BAD_REQUEST, "\"{0}\" alanına göre sıralanamaz. Geçerli alanlar: {1}");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    AuthErrorCode(HttpStatus httpStatus, String defaultMessage) {
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public HttpStatus httpStatus() {
        return httpStatus;
    }

    @Override
    public String defaultMessage() {
        return defaultMessage;
    }
}
