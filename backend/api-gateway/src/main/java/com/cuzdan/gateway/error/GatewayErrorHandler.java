package com.cuzdan.gateway.error;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ErrorCode;
import com.cuzdan.common.web.ErrorResponse;
import com.cuzdan.gateway.filter.GatewayAttributes;
import java.net.ConnectException;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebExceptionHandler;
import reactor.core.publisher.Mono;
import tools.jackson.databind.ObjectMapper;

/**
 * Gateway'deki tüm hataları servislerle aynı ErrorResponse formatına çevirir (plan §9.4).
 * Spring Boot'un varsayılan hata işleyicisinden (-1) önce çalışır.
 */
@Component
@Order(-2)
public class GatewayErrorHandler implements WebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GatewayErrorHandler.class);

    private static final Locale TR = Locale.forLanguageTag("tr-TR");

    private final ObjectMapper objectMapper;

    public GatewayErrorHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }
        String correlationId = exchange.getAttribute(GatewayAttributes.CORRELATION_ID);
        String path = exchange.getRequest().getPath().value();

        HttpStatus status;
        String code;
        String message;
        if (ex instanceof BaseException base) {
            status = base.getHttpStatus();
            code = base.getErrorCode().code();
            message = base.getMessage();
        } else {
            ErrorCode errorCode = map(ex);
            status = errorCode.httpStatus();
            code = errorCode.code();
            // Servislerdeki GlobalExceptionHandler gibi: 405 mesajındaki {0} yerine istek metodu
            message = errorCode == CommonErrorCode.METHOD_NOT_ALLOWED
                    ? new MessageFormat(errorCode.defaultMessage(), TR)
                            .format(new Object[] {exchange.getRequest().getMethod().name()})
                    : errorCode.defaultMessage();
            if (status.is5xxServerError()) {
                log.error("[{}] {} {} -> {}: {}", correlationId, exchange.getRequest().getMethod(), path,
                        code, ex.toString());
            }
        }

        ErrorResponse body = ErrorResponse.of(status, code, message, path, correlationId);
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        DataBuffer buffer = response.bufferFactory().wrap(objectMapper.writeValueAsBytes(body));
        return response.writeWith(Mono.just(buffer));
    }

    private static ErrorCode map(Throwable ex) {
        if (ex instanceof ResponseStatusException rse) {
            HttpStatusCode statusCode = rse.getStatusCode();
            return switch (statusCode.value()) {
                case 404 -> CommonErrorCode.ROUTE_NOT_FOUND;
                case 405 -> CommonErrorCode.METHOD_NOT_ALLOWED;
                case 429 -> CommonErrorCode.TOO_MANY_REQUESTS;
                // Eureka'da kayıtlı instance yok (503) veya servis zaman aşımı (504)
                case 502, 503, 504 -> CommonErrorCode.SERVICE_UNAVAILABLE;
                default -> statusCode.is4xxClientError() ? CommonErrorCode.MALFORMED_REQUEST
                        : CommonErrorCode.INTERNAL_ERROR;
            };
        }
        if (hasCause(ex, ConnectException.class) || hasCause(ex, TimeoutException.class)) {
            return CommonErrorCode.SERVICE_UNAVAILABLE;
        }
        return CommonErrorCode.INTERNAL_ERROR;
    }

    private static boolean hasCause(Throwable ex, Class<? extends Throwable> type) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (type.isInstance(t)) {
                return true;
            }
        }
        return false;
    }
}
