package com.cuzdan.common.feign;

import com.cuzdan.common.security.InternalApiKeyFilter;
import com.cuzdan.common.web.CorrelationIds;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import org.slf4j.MDC;

/**
 * Servisler arası her Feign çağrısına internal API anahtarını ve mevcut correlation id'yi ekler.
 * Böylece karşı servisin /internal/** uçları çağrıyı kabul eder ve iki servisin logları aynı id ile bağlanır.
 */
public class InternalFeignRequestInterceptor implements RequestInterceptor {

    private final String internalApiKey;

    public InternalFeignRequestInterceptor(String internalApiKey) {
        this.internalApiKey = internalApiKey;
    }

    @Override
    public void apply(RequestTemplate template) {
        template.header(InternalApiKeyFilter.HEADER, internalApiKey);
        String correlationId = MDC.get(CorrelationIds.MDC_KEY);
        if (correlationId != null) {
            template.header(CorrelationIds.HEADER, correlationId);
        }
    }
}
