package com.cuzdan.gateway.error;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.gateway.filter.GatewayAttributes;
import java.net.ConnectException;
import java.util.concurrent.TimeoutException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.test.StepVerifier;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Gateway'de oluşan her hata (rota yok, servis kapalı, istek sınırı, beklenmeyen istisna) istemciye
 * servislerle aynı ErrorResponse biçiminde dönmeli (plan §9.4); iç ayrıntı sızmamalı.
 */
class GatewayErrorHandlerTest {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final GatewayErrorHandler handler = new GatewayErrorHandler(mapper);

    private record Result(int status, JsonNode body, MediaType contentType) {
    }

    private Result handle(MockServerHttpRequest request, Throwable ex) {
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        exchange.getAttributes().put(GatewayAttributes.CORRELATION_ID, "corr-123");
        StepVerifier.create(handler.handle(exchange, ex)).verifyComplete();
        var response = exchange.getResponse();
        String json = response.getBodyAsString().block();
        return new Result(response.getStatusCode().value(), mapper.readTree(json),
                response.getHeaders().getContentType());
    }

    private Result handle(Throwable ex) {
        return handle(MockServerHttpRequest.get("/api/budget/x").build(), ex);
    }

    static Stream<Arguments> mappings() {
        return Stream.of(
                Arguments.of(new ResponseStatusException(HttpStatus.NOT_FOUND), 404, "ROUTE_NOT_FOUND"),
                Arguments.of(new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS), 429, "TOO_MANY_REQUESTS"),
                // Eureka'da instance yok / servis zaman aşımı
                Arguments.of(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE), 503, "SERVICE_UNAVAILABLE"),
                Arguments.of(new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT), 503, "SERVICE_UNAVAILABLE"),
                Arguments.of(new ResponseStatusException(HttpStatus.BAD_GATEWAY), 503, "SERVICE_UNAVAILABLE"),
                Arguments.of(new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE), 400, "MALFORMED_REQUEST"),
                Arguments.of(new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED), 500, "INTERNAL_ERROR"),
                // Servis kapalı: bağlantı reddi veya zaman aşımı, sarılmış olsa bile
                Arguments.of(new RuntimeException("wrap", new ConnectException("Connection refused")), 503,
                        "SERVICE_UNAVAILABLE"),
                Arguments.of(new IllegalStateException(new TimeoutException()), 503, "SERVICE_UNAVAILABLE"),
                // Uygulamanın kendi istisnası kodunu ve durumunu korur
                Arguments.of(new ResourceNotFoundException(CommonErrorCode.ROUTE_NOT_FOUND), 404, "ROUTE_NOT_FOUND"));
    }

    @ParameterizedTest(name = "{0} → {1} {2}")
    @MethodSource("mappings")
    void mapsToStandardErrorResponse(Throwable ex, int status, String code) {
        Result result = handle(ex);

        assertThat(result.status()).isEqualTo(status);
        assertThat(result.contentType()).isEqualTo(MediaType.APPLICATION_JSON);
        assertThat(result.body().get("status").asInt()).isEqualTo(status);
        assertThat(result.body().get("code").asString()).isEqualTo(code);
        assertThat(result.body().get("path").asString()).isEqualTo("/api/budget/x");
        assertThat(result.body().get("correlationId").asString()).isEqualTo("corr-123");
        assertThat(result.body().get("timestamp")).isNotNull();
    }

    @Test
    void unexpectedException_doesNotLeakInternalDetails() {
        Result result = handle(new IllegalStateException("jdbc:mysql://10.0.0.5 password=secret"));

        assertThat(result.status()).isEqualTo(500);
        assertThat(result.body().get("code").asString()).isEqualTo("INTERNAL_ERROR");
        assertThat(result.body().toString()).doesNotContain("secret", "jdbc", "IllegalStateException");
    }

    @Test
    void methodNotAllowed_namesTheMethod_insteadOfAPlaceholder() {
        Result result = handle(MockServerHttpRequest.delete("/api/budget/x").build(),
                new ResponseStatusException(HttpStatus.METHOD_NOT_ALLOWED));

        assertThat(result.status()).isEqualTo(405);
        assertThat(result.body().get("code").asString()).isEqualTo("METHOD_NOT_ALLOWED");
        assertThat(result.body().get("message").asString())
                .isEqualTo("Bu adres için DELETE metodu desteklenmiyor")
                .doesNotContain("{0}");
    }

    @Test
    void committedResponse_isLeftAlone() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/x").build());
        exchange.getResponse().setComplete().block();
        RuntimeException ex = new RuntimeException("geç hata");

        StepVerifier.create(handler.handle(exchange, ex)).expectErrorMatches(e -> e == ex).verify();
    }
}
