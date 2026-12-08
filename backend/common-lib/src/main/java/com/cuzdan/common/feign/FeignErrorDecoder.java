package com.cuzdan.common.feign;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.RemoteServiceException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import com.cuzdan.common.web.ErrorResponse;
import feign.Response;
import feign.codec.ErrorDecoder;
import java.io.IOException;
import java.io.InputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.ObjectMapper;

/**
 * Karşı servisin standart ErrorResponse'unu okur ve hata kodunu koruyarak RemoteServiceException'a çevirir.
 * Gövde okunamıyorsa (ör. servis çökmüş, HTML hata sayfası) 5xx → SERVICE_UNAVAILABLE olur.
 */
public class FeignErrorDecoder implements ErrorDecoder {

    private static final Logger log = LoggerFactory.getLogger(FeignErrorDecoder.class);

    private final ObjectMapper objectMapper;

    public FeignErrorDecoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Exception decode(String methodKey, Response response) {
        HttpStatus status = HttpStatus.resolve(response.status());
        ErrorResponse remote = readBody(response);
        if (remote != null && remote.code() != null && status != null) {
            log.debug("Feign {} -> {} {}", methodKey, status.value(), remote.code());
            return new RemoteServiceException(remote.code(), status, remote.message());
        }
        log.warn("Feign {} -> {} (standart hata gövdesi yok)", methodKey, response.status());
        return new ServiceUnavailableException(CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    private ErrorResponse readBody(Response response) {
        if (response.body() == null) {
            return null;
        }
        try (InputStream body = response.body().asInputStream()) {
            return objectMapper.readValue(body, ErrorResponse.class);
        } catch (IOException | RuntimeException ex) {
            return null;
        }
    }
}
