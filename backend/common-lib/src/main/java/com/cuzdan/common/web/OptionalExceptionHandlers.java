package com.cuzdan.common.web;

import com.cuzdan.common.exception.CommonErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import feign.FeignException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authorization.AuthorizationDeniedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Yalnızca ilgili kütüphane serviste varsa yüklenen hata yakalayıcılar.
 * Her biri CommonWebAutoConfiguration içinde @ConditionalOnClass ile ayrı ayrı kaydedilir;
 * böylece ör. Feign kullanmayan bir serviste FeignException sınıfı hiç yüklenmez.
 * GlobalExceptionHandler'dan önce çalışmaları için en yüksek önceliktedirler.
 */
public final class OptionalExceptionHandlers {

    private static final Logger log = LoggerFactory.getLogger(OptionalExceptionHandlers.class);

    private OptionalExceptionHandlers() {
    }

    /** @PreAuthorize vb. yetki hataları → 403. */
    @RestControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class SecurityHandler {

        @ExceptionHandler({AccessDeniedException.class, AuthorizationDeniedException.class})
        public ResponseEntity<ErrorResponse> handleAccessDenied(RuntimeException ex, HttpServletRequest request) {
            return GlobalExceptionHandler.build(CommonErrorCode.ACCESS_DENIED, request, List.of());
        }
    }

    /**
     * Unique/foreign key ihlalleri → 409 (SQL detayı kullanıcıya gösterilmez).
     * İyimser kilit çakışması → 409 CONCURRENT_MODIFICATION (ör. kullanıcı aboneliği durdururken job ücretlendirdi).
     */
    @RestControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class DataHandler {

        @ExceptionHandler(DataIntegrityViolationException.class)
        public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex,
                                                                 HttpServletRequest request) {
            log.warn("Veri bütünlüğü ihlali: {}", maskValues(ex.getMostSpecificCause().getMessage()));
            return GlobalExceptionHandler.build(CommonErrorCode.DATA_CONFLICT, request, List.of());
        }

        private static final java.util.regex.Pattern DUPLICATE_VALUE =
                java.util.regex.Pattern.compile("(?s)(Duplicate entry ')(.*)(' for key)");

        /**
         * MySQL'in tekil anahtar mesajı çakışan değeri içerir ("Duplicate entry 'ayse@x.com' for key 'uk_users_email'").
         * Kişisel veri log'a düşmesin: değer maskelenir, hangi kısıt olduğu (iz sürmek için yeterli) kalır.
         */
        static String maskValues(String message) {
            return message == null ? null : DUPLICATE_VALUE.matcher(message).replaceAll("$1***$3");
        }

        @ExceptionHandler(OptimisticLockingFailureException.class)
        public ResponseEntity<ErrorResponse> handleOptimisticLock(OptimisticLockingFailureException ex,
                                                                  HttpServletRequest request) {
            log.info("İyimser kilit çakışması: {}", ex.getMessage());
            return GlobalExceptionHandler.build(CommonErrorCode.CONCURRENT_MODIFICATION, request, List.of());
        }
    }

    /**
     * FeignErrorDecoder'ın çeviremediği Feign hataları (ör. bağlantı reddedildi, zaman aşımı) → 503.
     * Karşı servisin döndüğü standart hatalar zaten RemoteServiceException'a çevrilmiştir.
     */
    @RestControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class FeignHandler {

        @ExceptionHandler(FeignException.class)
        public ResponseEntity<ErrorResponse> handleFeign(FeignException ex, HttpServletRequest request) {
            log.error("Feign çağrısı başarısız: {}", ex.getMessage());
            return GlobalExceptionHandler.build(CommonErrorCode.SERVICE_UNAVAILABLE, request, List.of());
        }
    }

    /** Circuit breaker açıkken yapılan çağrılar → 503. */
    @RestControllerAdvice
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public static class CircuitBreakerHandler {

        @ExceptionHandler(CallNotPermittedException.class)
        public ResponseEntity<ErrorResponse> handleCallNotPermitted(CallNotPermittedException ex,
                                                                    HttpServletRequest request) {
            log.warn("Circuit breaker açık: {}", ex.getMessage());
            return GlobalExceptionHandler.build(CommonErrorCode.SERVICE_UNAVAILABLE, request, List.of());
        }
    }
}
