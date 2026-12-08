package com.cuzdan.common.exception;

/** 403 – kimliği bilinen ama yetkisi olmayan kullanıcı. */
public class ForbiddenException extends BaseException {

    public ForbiddenException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public ForbiddenException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode, cause, args);
    }
}
