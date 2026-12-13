package com.cuzdan.group.config;

import com.cuzdan.common.messaging.ConsumerQueue;
import org.springframework.amqp.core.Declarables;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * group-service'in dinlediği kuyruk (plan §11.1): {@code group.user-events.queue} ← {@code user.updated},
 * {@code user.deactivated}; DLQ'su {@code group.user-events.dlq}.
 */
@Configuration(proxyBeanMethods = false)
public class MessagingConfig {

    @Bean
    Declarables groupUserEventsQueue() {
        return ConsumerQueue.GROUP_USER_EVENTS.declarables();
    }
}
