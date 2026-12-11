package com.cuzdan.common.exception;

import org.springframework.http.HttpStatus;

/** Tüm servislerin ve gateway'in ortak kullandığı hata kodları. */
public enum CommonErrorCode implements ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "İstek doğrulanamadı"),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "İstek gövdesi okunamadı"),
    INVALID_PARAMETER(HttpStatus.BAD_REQUEST, "Geçersiz parametre: {0}"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Bu işlem için giriş yapmalısınız"),
    AUTH_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "Oturum bilgisi geçersiz"),
    AUTH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Oturumun süresi doldu"),
    /** Token imzası ve süresi geçerli ama logout / şifre değişimiyle iptal edilmiş (kara liste). */
    AUTH_TOKEN_REVOKED(HttpStatus.UNAUTHORIZED, "Oturum sonlandırılmış, lütfen tekrar giriş yapın"),
    INTERNAL_API_KEY_INVALID(HttpStatus.UNAUTHORIZED, "Servis anahtarı geçersiz"),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "Bu işlem için yetkiniz yok"),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "{0} bulunamadı"),
    ROUTE_NOT_FOUND(HttpStatus.NOT_FOUND, "İstenen adres bulunamadı"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Bu adres için {0} metodu desteklenmiyor"),
    DATA_CONFLICT(HttpStatus.CONFLICT, "Kayıt mevcut verilerle çakışıyor"),
    /** İyimser kilit (@Version): kayıt okunduktan sonra başka bir istek ya da job tarafından değiştirildi. */
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT, "Kayıt bu sırada başka bir işlemle değişti, sayfayı yenileyip tekrar deneyin"),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Çok fazla istek gönderildi, lütfen biraz bekleyin"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu"),
    SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Bağımlı servis şu anda yanıt vermiyor");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    CommonErrorCode(HttpStatus httpStatus, String defaultMessage) {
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
