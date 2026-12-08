package com.cuzdan.common.event;

import com.cuzdan.common.web.CorrelationIds;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.MDC;

/**
 * Servisler arası olay zarfı (plan §11.2). Faz 1–5'te Spring ApplicationEvent olarak,
 * Faz 6'dan itibaren RabbitMQ mesajı olarak taşınır; iş kodu değişmez.
 * eventId, tüketicilerin aynı mesajı iki kez işlememesi (idempotency) için kullanılır.
 *
 * @param eventType routing key ile aynı, ör. {@code group.expense.created}
 * @param producer  olayı yayınlayan servis, ör. {@code group-service}
 */
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        String producer,
        String correlationId,
        T payload) {

    public static <T> EventEnvelope<T> of(String eventType, String producer, T payload) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, Instant.now(), producer,
                MDC.get(CorrelationIds.MDC_KEY), payload);
    }
}
