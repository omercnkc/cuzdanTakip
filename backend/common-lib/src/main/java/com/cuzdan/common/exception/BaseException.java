package com.cuzdan.common.exception;

import java.text.MessageFormat;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/**
 * Uygulamanın bilinçli olarak fırlattığı tüm istisnaların kökü.
 * HTTP durumu {@link ErrorCode}'dan gelir (tek doğruluk kaynağı); alt sınıflar okunabilirlik ve
 * tipe göre yakalama içindir. GlobalExceptionHandler bunu standart ErrorResponse'a çevirir.
 */
public class BaseException extends RuntimeException {

    private final transient ErrorCode errorCode;
    private final transient Object[] args;

    public BaseException(ErrorCode errorCode, Object... args) {
        this(errorCode, null, args);
    }

    public BaseException(ErrorCode errorCode, Throwable cause, Object... args) {
        super(format(errorCode.defaultMessage(), args), cause);
        this.errorCode = errorCode;
        this.args = args == null ? new Object[0] : args.clone();
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public HttpStatus getHttpStatus() {
        return errorCode.httpStatus();
    }

    public Object[] getArgs() {
        return args.clone();
    }

    private static String format(String pattern, Object... args) {
        if (args == null || args.length == 0) {
            return pattern;
        }
        return new MessageFormat(pattern, Locale.forLanguageTag("tr-TR")).format(args);
    }
}
