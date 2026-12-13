package com.cuzdan.notification.exception;

import com.cuzdan.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** notification-service'e özel hata kodları (plan §9.3). Ortak kodlar common-lib'deki CommonErrorCode'dadır. */
public enum NotificationErrorCode implements ErrorCode {

    /** Bildirim yok ya da başka kullanıcıya ait (varlığı sızdırılmaz). */
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Bildirim bulunamadı");

    private final HttpStatus httpStatus;
    private final String defaultMessage;

    NotificationErrorCode(HttpStatus httpStatus, String defaultMessage) {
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
