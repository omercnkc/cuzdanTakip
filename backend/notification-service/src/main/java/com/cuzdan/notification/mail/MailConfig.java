package com.cuzdan.notification.mail;

import java.util.Map;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * E-posta bildirimi (6.11) yalnızca {@code cuzdan.mail.enabled=true} iken kurulur. Kapalıyken
 * {@link OutgoingEmail} olaylarını dinleyen kimse olmaz, olaylar sessizce boşa gider.
 * <p>
 * {@code @EnableAsync}: gönderim Spring Boot'un {@code applicationTaskExecutor} havuzunda yapılır. Havuz
 * {@link TaskDecorator} bean'ini kendiliğinden kullanır: MDC (correlationId) asenkron thread'e kopyalanır, böylece
 * e-posta log'ları ve S4 isteği olayın correlation id'sini taşır.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(MailProperties.class)
public class MailConfig {

    @Configuration(proxyBeanMethods = false)
    @EnableAsync
    @ConditionalOnBooleanProperty(name = "cuzdan.mail.enabled")
    static class AsyncMail {

        @Bean
        TaskDecorator mdcTaskDecorator() {
            return task -> {
                Map<String, String> context = MDC.getCopyOfContextMap();
                return () -> {
                    Map<String, String> previous = MDC.getCopyOfContextMap();
                    if (context != null) {
                        MDC.setContextMap(context);
                    }
                    try {
                        task.run();
                    } finally {
                        if (previous != null) {
                            MDC.setContextMap(previous);
                        } else {
                            MDC.clear();
                        }
                    }
                };
            };
        }
    }
}
