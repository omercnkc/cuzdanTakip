package com.cuzdan.group.messaging;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.ConsumerQueue;
import com.cuzdan.common.messaging.IdempotentEventProcessor;
import com.cuzdan.group.service.UserEventService;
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
 * {@code group.user-events.queue} tüketicisi (6.5): auth-service'in {@code user.updated} ve
 * {@code user.deactivated} olayları. Mesajın {@code type} başlığına göre gövde group-service'in kendi kopyasına
 * açılır; iş {@link IdempotentEventProcessor} içinde yapılır (aynı olay iki kez işlenmez, hata olursa geri alınır
 * ve yeniden denenir, 3 denemeden sonra DLQ).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserEventListener {

    static final String USER_UPDATED = "user.updated";
    static final String USER_DEACTIVATED = "user.deactivated";

    /** auth-service'teki UserUpdatedEvent'in group-service kopyası. */
    public record UserUpdated(Long userId, String email, String firstName, String lastName) {
    }

    /** auth-service'teki UserDeactivatedEvent'in kopyası. */
    public record UserDeactivated(Long userId) {
    }

    private static final ParameterizedTypeReference<EventEnvelope<UserUpdated>> UPDATED =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<EventEnvelope<UserDeactivated>> DEACTIVATED =
            new ParameterizedTypeReference<>() { };
    private static final ParameterizedTypeReference<EventEnvelope<Map<String, Object>>> ANY =
            new ParameterizedTypeReference<>() { };

    private final IdempotentEventProcessor idempotent;
    private final UserEventService userEvents;
    private final MessageConverter messageConverter;

    @RabbitListener(queues = ConsumerQueue.Names.GROUP_USER_EVENTS)
    public void onMessage(Message message) {
        String type = message.getMessageProperties().getType();
        if (type == null) {
            type = String.valueOf(convert(message, ANY).eventType());
        }
        switch (type) {
            case USER_UPDATED -> {
                EventEnvelope<UserUpdated> envelope = convert(message, UPDATED);
                UserUpdated user = envelope.payload();
                idempotent.process(envelope, () -> userEvents.userUpdated(user.userId(), user.email(),
                        user.firstName(), user.lastName()));
            }
            case USER_DEACTIVATED -> {
                EventEnvelope<UserDeactivated> envelope = convert(message, DEACTIVATED);
                idempotent.process(envelope, () -> userEvents.userDeactivated(envelope.payload().userId()));
            }
            default -> log.warn("Beklenmeyen olay tipi atlandı: {} messageId={}", type,
                    message.getMessageProperties().getMessageId());
        }
    }

    @SuppressWarnings("unchecked")
    private <T> T convert(Message message, ParameterizedTypeReference<T> type) {
        return (T) ((SmartMessageConverter) messageConverter).fromMessage(message, type);
    }
}
