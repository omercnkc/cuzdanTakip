package com.cuzdan.common.web;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.validation.FieldError;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Servlet tabanlı servislerin ortak hata yakalayıcısı. CommonWebAutoConfiguration ile her
 * servise otomatik eklenir. En düşük önceliktedir: Security/JPA/Feign hatalarını yakalayan
 * advice'lar (bkz. OptionalExceptionHandlers) önce çalışır, son çare {@code Exception} burada yakalanır.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BaseException.class)
    public ResponseEntity<ErrorResponse> handleBase(BaseException ex, HttpServletRequest request) {
        if (ex.getHttpStatus().is5xxServerError()) {
            log.error("{}: {}", ex.getErrorCode().code(), ex.getMessage(), ex);
        } else {
            log.debug("{}: {}", ex.getErrorCode().code(), ex.getMessage());
        }
        return build(ex.getHttpStatus(), ex.getErrorCode().code(), ex.getMessage(), request, List.of());
    }

    /**
     * @Valid @RequestBody ve @Valid @ModelAttribute (query parametresi nesneleri) doğrulama hataları:
     * alan bazında listelenir.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleBodyValidation(MethodArgumentNotValidException ex,
                                                              HttpServletRequest request) {
        List<ErrorResponse.FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ErrorResponse.FieldViolation(fe.getField(), messageOf(fe)))
                .toList();
        return build(CommonErrorCode.VALIDATION_FAILED, request, violations);
    }

    /**
     * Tip dönüşümü hatası (ör. {@code ?type=FOO}, {@code ?startDate=10.12.2026}): Spring'in mesajı İngilizce
     * ve iç sınıf adlarını içerir ("Failed to convert ... com.cuzdan..."); kullanıcıya genel mesaj gösterilir.
     */
    static String messageOf(FieldError fieldError) {
        return fieldError.isBindingFailure() ? INVALID_VALUE_MESSAGE : fieldError.getDefaultMessage();
    }

    static final String INVALID_VALUE_MESSAGE = "Geçersiz değer";

    /** @PathVariable / @RequestParam üzerindeki doğrulama hataları (Spring 6.1+). */
    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidation(HandlerMethodValidationException ex,
                                                                HttpServletRequest request) {
        List<ErrorResponse.FieldViolation> violations = ex.getParameterValidationResults().stream()
                .flatMap(result -> result.getResolvableErrors().stream()
                        .map(err -> new ErrorResponse.FieldViolation(
                                result.getMethodParameter().getParameterName(), err.getDefaultMessage())))
                .toList();
        return build(CommonErrorCode.VALIDATION_FAILED, request, violations);
    }

    /** Servis katmanında @Validated ile yapılan doğrulama hataları. */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
                                                                   HttpServletRequest request) {
        List<ErrorResponse.FieldViolation> violations = ex.getConstraintViolations().stream()
                .map(v -> new ErrorResponse.FieldViolation(lastNode(v.getPropertyPath().toString()), v.getMessage()))
                .toList();
        return build(CommonErrorCode.VALIDATION_FAILED, request, violations);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleNotReadable(HttpMessageNotReadableException ex,
                                                           HttpServletRequest request) {
        return build(CommonErrorCode.MALFORMED_REQUEST, request, List.of());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException ex,
                                                            HttpServletRequest request) {
        return build(CommonErrorCode.INVALID_PARAMETER, request, List.of(), ex.getParameterName());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex,
                                                            HttpServletRequest request) {
        return build(CommonErrorCode.INVALID_PARAMETER, request, List.of(), ex.getName());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return build(CommonErrorCode.ROUTE_NOT_FOUND, request, List.of());
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                  HttpServletRequest request) {
        return build(CommonErrorCode.METHOD_NOT_ALLOWED, request, List.of(), ex.getMethod());
    }

    /** Son çare: detay loglanır, kullanıcıya genel mesaj dönülür (iç bilgi sızdırılmaz). */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Beklenmeyen hata: {} {}", request.getMethod(), request.getRequestURI(), ex);
        return build(CommonErrorCode.INTERNAL_ERROR, request, List.of());
    }

    // ---------------------------------------------------------------- yardımcılar

    static ResponseEntity<ErrorResponse> build(ErrorCode code, HttpServletRequest request,
                                               List<ErrorResponse.FieldViolation> violations, Object... args) {
        BaseException formatted = new BaseException(code, args);
        return build(code.httpStatus(), code.code(), formatted.getMessage(), request, violations);
    }

    static ResponseEntity<ErrorResponse> build(HttpStatus status, String code, String message,
                                               HttpServletRequest request,
                                               List<ErrorResponse.FieldViolation> violations) {
        ErrorResponse body = ErrorResponse.of(status, code, message, request.getRequestURI(),
                MDC.get(CorrelationIds.MDC_KEY), violations);
        return ResponseEntity.status(status).body(body);
    }

    private static String lastNode(String propertyPath) {
        int dot = propertyPath.lastIndexOf('.');
        return dot >= 0 ? propertyPath.substring(dot + 1) : propertyPath;
    }
}
