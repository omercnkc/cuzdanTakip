package com.cuzdan.common.security;

import com.cuzdan.common.exception.ErrorCode;
import com.cuzdan.common.web.CorrelationIds;
import com.cuzdan.common.web.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;

/**
 * Filtre zincirinde (controller'a ulaşmadan) oluşan hataları standart ErrorResponse olarak yazar.
 * Filtreler @RestControllerAdvice'ın kapsamı dışında kaldığı için bu sınıf gerekir.
 */
public class SecurityErrorWriter {

    private final ObjectMapper objectMapper;

    public SecurityErrorWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code) throws IOException {
        ErrorResponse body = ErrorResponse.of(code.httpStatus(), code.code(), code.defaultMessage(),
                request.getRequestURI(), MDC.get(CorrelationIds.MDC_KEY));
        response.setStatus(code.httpStatus().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), body);
    }
}
