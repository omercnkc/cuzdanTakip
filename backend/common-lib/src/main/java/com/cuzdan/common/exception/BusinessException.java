package com.cuzdan.common.exception;

/** 422 – iş kuralı ihlali (ör. SPLIT_SUM_MISMATCH). */
public class BusinessException extends BaseException {

    public BusinessException(ErrorCode errorCode, Object... args) {
        super(errorCode, args);
    }

    public BusinessException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(errorCode, cause, args);
    }
}
