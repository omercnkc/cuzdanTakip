package com.cuzdan.notification.config;

import com.cuzdan.common.messaging.ConsumerQueue;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * notification-service'in dinlediği kuyruk (plan §11.1): {@code notification.queue} ← kullanıcı, duyuru, grup, bütçe,
 * abonelik, fatura ve aylık özet olayları; DLQ'su {@code notification.dlq}.
 */
@Configuration(proxyBeanMethods = false)
public class MessagingConfig {

    @Bean
    Declarables notificationQueue() {
        return ConsumerQueue.NOTIFICATION.declarables();
    }
}
