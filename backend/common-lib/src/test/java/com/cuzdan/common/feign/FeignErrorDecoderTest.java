package com.cuzdan.common.feign;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.RemoteServiceException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import feign.Request;
import feign.Response;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

/**
 * Karşı servisin hatası çağırana kodu korunarak taşınmalı: ör. auth-service'in USER_NOT_FOUND'u
 * group-service'ten de USER_NOT_FOUND/404 olarak dönmeli; okunamayan yanıt ise 503'e dönüşmeli.
 */
class FeignErrorDecoderTest {

    private final FeignErrorDecoder decoder = new FeignErrorDecoder(JsonMapper.builder().build());

    private static Response response(int status, String body) {
        Request request = Request.create(Request.HttpMethod.GET, "http://auth-service/internal/users/9",
                Map.of(), null, StandardCharsets.UTF_8, null);
        Response.Builder builder = Response.builder().status(status).request(request).headers(Map.of());
        if (body != null) {
            builder.body(body, StandardCharsets.UTF_8);
        }
        return builder.build();
    }

    @Test
    void standardErrorBody_keepsRemoteCodeStatusAndMessage() {
        String body = """
                {"timestamp":"2026-12-14T10:00:00Z","status":404,"error":"Not Found",
                 "code":"USER_NOT_FOUND","message":"Kullanıcı bulunamadı","path":"/internal/users/9"}""";

        Exception ex = decoder.decode("AuthUserClient#findById(Long)", response(404, body));

        assertThat(ex).isInstanceOf(RemoteServiceException.class);
        BaseException remote = (BaseException) ex;
        assertThat(remote.getErrorCode().code()).isEqualTo("USER_NOT_FOUND");
        assertThat(remote.getHttpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(remote.getErrorCode().defaultMessage()).isEqualTo("Kullanıcı bulunamadı");
    }

    @Test
    void businessRuleError_422_isPropagatedAsIs() {
        String body = """
                {"status":422,"code":"SETTLEMENT_EXCEEDS_DEBT","message":"Ödeme borçtan fazla olamaz"}""";

        BaseException ex = (BaseException) decoder.decode("m", response(422, body));

        assertThat(ex.getHttpStatus().value()).isEqualTo(422);
        assertThat(ex.getErrorCode().code()).isEqualTo("SETTLEMENT_EXCEEDS_DEBT");
    }

    @Test
    void htmlErrorPage_becomesServiceUnavailable() {
        Exception ex = decoder.decode("m", response(502, "<html><body>Bad Gateway</body></html>"));

        assertThat(ex).isInstanceOf(ServiceUnavailableException.class);
        assertThat(((BaseException) ex).getErrorCode()).isEqualTo(CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    void emptyBody_becomesServiceUnavailable() {
        assertThat(decoder.decode("m", response(503, null))).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void jsonWithoutCode_becomesServiceUnavailable() {
        // ör. Spring'in varsayılan hata gövdesi: standart ErrorResponse değil, kodu yok
        Exception ex = decoder.decode("m", response(500, "{\"status\":500,\"error\":\"Internal Server Error\"}"));

        assertThat(ex).isInstanceOf(ServiceUnavailableException.class);
    }

    @Test
    void unknownHttpStatus_becomesServiceUnavailable() {
        Exception ex = decoder.decode("m", response(599, "{\"code\":\"X\",\"message\":\"?\"}"));

        assertThat(ex).isInstanceOf(ServiceUnavailableException.class);
    }
}
