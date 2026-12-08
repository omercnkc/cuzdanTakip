package com.cuzdan.common.exception;

/** 503 – Feign / circuit breaker: bağımlı servis yanıt vermiyor. */
public class ServiceUnavailableException extends BaseException {

    public ServiceUnavailableException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public ServiceUnavailableException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode, cause, args);
    }
}
