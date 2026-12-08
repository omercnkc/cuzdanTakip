package com.cuzdan.common.autoconfigure;

import com.cuzdan.common.feign.FeignErrorDecoder;
import com.cuzdan.common.feign.InternalFeignRequestInterceptor;
import com.cuzdan.common.security.CommonSecurityProperties;
import feign.codec.ErrorDecoder;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.ObjectMapper;

/** Feign kullanan servislerde tüm @FeignClient'lara uygulanan ortak interceptor ve hata çözücü. */
@AutoConfiguration(after = CommonJwtAutoConfiguration.class)
@ConditionalOnClass(name = "feign.RequestInterceptor")
public class CommonFeignAutoConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "cuzdan.security", name = "internal-api-key")
    public InternalFeignRequestInterceptor internalFeignRequestInterceptor(CommonSecurityProperties properties) {
        return new InternalFeignRequestInterceptor(properties.getInternalApiKey());
    }

    @Bean
    @ConditionalOnMissingBean(ErrorDecoder.class)
    public ErrorDecoder feignErrorDecoder(ObjectMapper objectMapper) {
        return new FeignErrorDecoder(objectMapper);
    }
}
