package com.cuzdan.common.autoconfigure;

import com.cuzdan.common.web.CorrelationIdFilter;
import com.cuzdan.common.web.GlobalExceptionHandler;
import com.cuzdan.common.web.OptionalExceptionHandlers;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/**
 * Servlet tabanlı servisler için: correlation id filtresi ve ortak hata yakalayıcılar.
 * Reaktif api-gateway'de yüklenmez (onun kendi WebExceptionHandler'ı vardır).
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class CommonWebAutoConfiguration {

    @Bean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    /** Spring Security zincirinden (-100) de önce çalışır; böylece 401 logları da correlation id taşır. */
    @Bean
    public FilterRegistrationBean<CorrelationIdFilter> correlationIdFilter() {
        FilterRegistrationBean<CorrelationIdFilter> registration = new FilterRegistrationBean<>(new CorrelationIdFilter());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.security.access.AccessDeniedException")
    static class SecurityHandlerConfig {
        @Bean
        OptionalExceptionHandlers.SecurityHandler securityExceptionHandler() {
            return new OptionalExceptionHandlers.SecurityHandler();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "org.springframework.dao.DataIntegrityViolationException")
    static class DataHandlerConfig {
        @Bean
        OptionalExceptionHandlers.DataHandler dataExceptionHandler() {
            return new OptionalExceptionHandlers.DataHandler();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "feign.FeignException")
    static class FeignHandlerConfig {
        @Bean
        OptionalExceptionHandlers.FeignHandler feignExceptionHandler() {
            return new OptionalExceptionHandlers.FeignHandler();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = "io.github.resilience4j.circuitbreaker.CallNotPermittedException")
    static class CircuitBreakerHandlerConfig {
        @Bean
        OptionalExceptionHandlers.CircuitBreakerHandler circuitBreakerExceptionHandler() {
            return new OptionalExceptionHandlers.CircuitBreakerHandler();
        }
    }
}
