package com.cuzdan.common.messaging;

import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.TopicExchange;

/** Her serviste ortak exchange'ler: üretici de tüketici de aynı tanımı yapar (plan §11.1). */
public final class MessagingTopology {

    private MessagingTopology() {
    }

    /** Olayların yayınlandığı topic exchange; kalıcı, broker yeniden başlasa da durur. */
    public static TopicExchange eventsExchange() {
        return ExchangeBuilder.topicExchange(MessagingConstants.EVENTS_EXCHANGE).durable(true).build();
    }

    /** Denemesi tükenen mesajları kuyruk adıyla DLQ'suna yönlendiren direct exchange. */
    public static DirectExchange deadLetterExchange() {
        return ExchangeBuilder.directExchange(MessagingConstants.DEAD_LETTER_EXCHANGE).durable(true).build();
    }

    public static Declarables exchanges() {
        return new Declarables(eventsExchange(), deadLetterExchange());
    }
}
