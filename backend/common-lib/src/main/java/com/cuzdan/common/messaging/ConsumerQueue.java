package com.cuzdan.common.messaging;

import java.util.ArrayList;
import java.util.List;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/**
 * Tüketici kuyruklarının tek kataloğu (plan §11.1). Kuyruğu, onu dinleyen servis kendi tanımlar:
 * <pre>
 * &#64;Bean
 * Declarables groupExpenseQueue() {
 *     return ConsumerQueue.BUDGET_GROUP_EXPENSE.declarables();
 * }
 * </pre>
 * {@link #declarables()} dört şey üretir: kalıcı (durable) kuyruk, onun {@code .dlq} karşılığı, kuyruğun
 * {@code cuzdan.events}'e routing key bağlamaları ve DLQ'nun {@code cuzdan.dlx}'e bağlaması. Kuyruk,
 * reddedilen mesajı {@code x-dead-letter-exchange=cuzdan.dlx} ile DLQ'ya yollar.
 */
public enum ConsumerQueue {

    /** budget-service: grup harcamasını kişisel gider olarak yansıtır (6.4). */
    BUDGET_GROUP_EXPENSE(Names.BUDGET_GROUP_EXPENSE, "group.expense.*"),

    /** group-service: kullanıcı ad/e-posta değişikliği ve hesap kapatma (6.5). */
    GROUP_USER_EVENTS(Names.GROUP_USER_EVENTS, "user.updated", "user.deactivated"),

    /** notification-service: bildirim üreten tüm olaylar (6.6). */
    NOTIFICATION(Names.NOTIFICATION,
            "user.registered", "user.deactivated", "admin.announcement.*",
            "group.member.*", "group.expense.*", "group.settlement.*", "group.debt.*",
            "budget.#", "subscription.#", "bill.#", "monthly.#");

    /**
     * Kuyruk adları derleme zamanı sabiti olarak: {@code @RabbitListener(queues = ConsumerQueue.Names.NOTIFICATION)}
     * gibi anotasyonlarda kullanılabilsin (anotasyon enum metodunu çağıramaz).
     */
    public static final class Names {
        public static final String BUDGET_GROUP_EXPENSE = "budget.group-expense.queue";
        public static final String GROUP_USER_EVENTS = "group.user-events.queue";
        public static final String NOTIFICATION = "notification.queue";

        private Names() {
        }
    }

    private final String queueName;
    private final List<String> routingKeys;

    ConsumerQueue(String queueName, String... routingKeys) {
        this.queueName = queueName;
        this.routingKeys = List.of(routingKeys);
    }

    public String queueName() {
        return queueName;
    }

    /** {@code budget.group-expense.queue} → {@code budget.group-expense.dlq}. */
    public String deadLetterQueueName() {
        return queueName.endsWith(".queue")
                ? queueName.substring(0, queueName.length() - ".queue".length()) + ".dlq"
                : queueName + ".dlq";
    }

    public List<String> routingKeys() {
        return routingKeys;
    }

    public Declarables declarables() {
        Queue queue = QueueBuilder.durable(queueName)
                .deadLetterExchange(MessagingConstants.DEAD_LETTER_EXCHANGE)
                // DLQ'yu kuyruk adıyla bul: orijinal routing key'ler (group.expense.created) DLX'te anlamsız
                .deadLetterRoutingKey(queueName)
                .build();
        Queue deadLetterQueue = QueueBuilder.durable(deadLetterQueueName()).build();
        // Aynı adla tekrar tanımlamak zararsızdır: RabbitAdmin "yoksa oluştur" der
        TopicExchange events = MessagingTopology.eventsExchange();
        DirectExchange deadLetters = MessagingTopology.deadLetterExchange();

        List<Declarable> all = new ArrayList<>(List.of(queue, deadLetterQueue));
        routingKeys.forEach(key -> all.add(BindingBuilder.bind(queue).to(events).with(key)));
        Binding dlqBinding = BindingBuilder.bind(deadLetterQueue).to(deadLetters).with(queueName);
        all.add(dlqBinding);
        return new Declarables(all);
    }
}
