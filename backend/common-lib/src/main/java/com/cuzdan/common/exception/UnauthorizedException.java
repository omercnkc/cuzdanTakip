package com.cuzdan.common.exception;

/** 401 – kimlik doğrulanamadı (token yok/geçersiz/süresi dolmuş). */
public class UnauthorizedException extends BaseException {

    public UnauthorizedException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public UnauthorizedException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode, cause, args);
    }
}
