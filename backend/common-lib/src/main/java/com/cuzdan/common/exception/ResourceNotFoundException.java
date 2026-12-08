package com.cuzdan.common.exception;

/** 404 – kayıt yok ya da kullanıcıya ait değil (varlığı sızdırmamak için 403 yerine). */
public class ResourceNotFoundException extends BaseException {

    public ResourceNotFoundException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public ResourceNotFoundException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode, cause, args);
    }
}
