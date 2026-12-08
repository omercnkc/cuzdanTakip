package com.cuzdan.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Feign ile çağrılan servisin döndürdüğü hata. Karşı servisin kodu, durumu ve mesajı
 * aynen korunur; böylece ör. auth-service'in USER_NOT_FOUND'u group-service'ten de aynı kodla döner.
 */
public class RemoteServiceException extends BaseException {

    public RemoteServiceException(String code, HttpStatus status, String message) {
        super(new RemoteErrorCode(code, status, message));
    }

    private record RemoteErrorCode(String code, HttpStatus httpStatus, String defaultMessage) implements ErrorCode {
    }
}
