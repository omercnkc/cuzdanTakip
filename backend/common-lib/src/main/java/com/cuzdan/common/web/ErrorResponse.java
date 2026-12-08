package com.cuzdan.common.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;

/**
 * Tüm servislerin ve gateway'in döndüğü standart hata gövdesi (plan §9.1).
 * validationErrors yalnızca doluysa JSON'a yazılır.
 */
@JsonInclude(JsonInclude.Include.NON_EMPTY)
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String code,
        String message,
        String path,
        String correlationId,
        List<FieldViolation> validationErrors) {

    public record FieldViolation(String field, String message) {
    }

    public static ErrorResponse of(HttpStatus status, String code, String message, String path,
                                   String correlationId) {
        return of(status, code, message, path, correlationId, List.of());
    }

    public static ErrorResponse of(HttpStatus status, String code, String message, String path,
                                   String correlationId, List<FieldViolation> validationErrors) {
        return new ErrorResponse(Instant.now(), status.value(), status.getReasonPhrase(), code, message,
                path, correlationId, validationErrors);
    }
}
