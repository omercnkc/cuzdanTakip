package com.cuzdan.common.exception;

/** 409 – mevcut veriyle çakışma (ör. USER_EMAIL_EXISTS). */
public class ConflictException extends BaseException {

    public ConflictException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public ConflictException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode, cause, args);
    }
}
