package com.cuzdan.budget.messaging;

import com.cuzdan.budget.messaging.GroupExpenseMessages.Created;
import com.cuzdan.budget.messaging.GroupExpenseMessages.Deleted;
import com.cuzdan.budget.messaging.GroupExpenseMessages.Updated;
import com.cuzdan.budget.service.GroupExpenseMirrorService;
import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.common.messaging.IdempotentEventProcessor;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.amqp.support.converter.SmartMessageConverter;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;

/**
 * {@code budget.group-expense.queue} tüketicisi (6.4). Kuyrukta üç olay tipi var; mesajın {@code type} başlığına
 * (= eventType, üretici adaptör yazar) bakıp gövdeyi doğru kopyaya açar. Her olay {@link IdempotentEventProcessor}
 * içinde işlenir: aynı eventId ikinci kez gelirse atlanır, iş hata verirse hiçbir şey kalmaz ve mesaj yeniden
 * denenir (3 deneme sonra DLQ).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GroupExpenseEventListener {

    private static final ParameterizedTypeReference<EventEnvelope<Created>> CREATED =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<EventEnvelope<Updated>> UPDATED =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<EventEnvelope<Deleted>> DELETED =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<EventEnvelope<Map<String, Object>>> ANY =
            new ParameterizedTypeReference<>() { };

    private final IdempotentEventProcessor idempotent;
    private final GroupExpenseMirrorService mirror;
    private final MessageConverter messageConverter;

    @RabbitListener(queues = ConsumerQueue.Names.BUDGET_GROUP_EXPENSE)
    public void onMessage(Message message) {
        String type = eventType(message);
        switch (type) {
            case GroupExpenseMessages.CREATED -> {
                EventEnvelope<Created> envelope = convert(message, CREATED);
                idempotent.process(envelope, () -> mirror.sync(envelope.payload().snapshot()));
            }
            case GroupExpenseMessages.UPDATED -> {
                EventEnvelope<Updated> envelope = convert(message, UPDATED);
                idempotent.process(envelope, () -> mirror.sync(envelope.payload().snapshot()));
            }
            case GroupExpenseMessages.DELETED -> {
                EventEnvelope<Deleted> envelope = convert(message, DELETED);
                idempotent.process(envelope, () -> mirror.remove(envelope.payload().expenseId()));
            }
            default -> log.warn("Beklenmeyen olay tipi atlandı: {} messageId={}", type,
                    message.getMessageProperties().getMessageId());
        }
    }

    /** Başlık yoksa (elle gönderilmiş mesaj) zarfın kendisinden okunur. */
    private String eventType(Message message) {
        String type = message.getMessageProperties().getType();
        return type != null ? type : String.valueOf(convert(message, ANY).eventType());
    }

    @SuppressWarnings("unchecked")
    private <T> T convert(Message message, ParameterizedTypeReference<T> type) {
        return (T) ((SmartMessageConverter) messageConverter).fromMessage(message, type);
    }
}
