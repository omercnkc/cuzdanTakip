package com.cuzdan.common.messaging;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.web.CorrelationIds;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Spring {@code ApplicationEvent} → RabbitMQ adaptörü (plan §11.3). {@link IntegrationEvent} olan her olayı
 * işlem commit edildikten SONRA zarfa ({@link EventEnvelope}) koyar ve {@code cuzdan.events} exchange'ine
 * routing key = eventType ile gönderir. İşlem geri alınırsa olay hiç gitmez: "kayıt yok ama bildirim gitti"
 * durumu oluşmaz.
 *
 * <p>{@code fallbackExecution = true}: işlem dışında yayınlanan olaylar (ör. zamanlanmış işler) hemen gönderilir;
 * yoksa sessizce kaybolurlardı.
 *
 * <p>Gönderim hatası iş işlemini geri alamaz (commit çoktan oldu); bu yüzden hata yutulur ve ERROR olarak
 * log'lanır. Bu, plan §11.3'te kabul edilen "en az bir kez, outbox yok" sınırıdır.
 */
public class IntegrationEventRelay {

    private static final Logger log = LoggerFactory.getLogger(IntegrationEventRelay.class);

    private final RabbitTemplate rabbitTemplate;
    private final String exchange;
    private final String producer;

    public IntegrationEventRelay(RabbitTemplate rabbitTemplate, String exchange, String producer) {
        this.rabbitTemplate = rabbitTemplate;
        this.exchange = exchange;
        this.producer = producer;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void relay(IntegrationEvent event) {
        publish(event);
    }

    /** Zarfı oluşturur ve gönderir; dönen zarf test ve log için. Hata fırlatmaz. */
    public EventEnvelope<IntegrationEvent> publish(IntegrationEvent event) {
        EventEnvelope<IntegrationEvent> envelope = EventEnvelope.of(event.eventType(), producer, event);
        String eventId = envelope.eventId().toString();
        CorrelationData confirm = new CorrelationData(eventId);
        confirm.getFuture().whenComplete((result, error) -> {
            // Yalnızca publisher confirms açıksa (6.2) tamamlanır; broker reddederse iz kalsın.
            if (error != null || (result != null && !result.ack())) {
                log.error("Olay broker tarafından onaylanmadı: {} eventId={} sebep={}", envelope.eventType(),
                        eventId, error != null ? error.getMessage() : result.reason());
            }
        });
        try {
            rabbitTemplate.convertAndSend(exchange, envelope.eventType(), envelope, headers(envelope), confirm);
            log.info("Olay gönderildi: {} eventId={}", envelope.eventType(), eventId);
        } catch (RuntimeException e) {
            log.error("Olay gönderilemedi: {} eventId={} hata={}", envelope.eventType(), eventId, e.toString());
        }
        return envelope;
    }

    private static MessagePostProcessor headers(EventEnvelope<?> envelope) {
        return message -> {
            MessageProperties props = message.getMessageProperties();
            props.setMessageId(envelope.eventId().toString());
            props.setType(envelope.eventType());
            props.setAppId(envelope.producer());
            props.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            props.setHeader(MessagingConstants.HEADER_PRODUCER, envelope.producer());
            String correlationId = envelope.correlationId() != null
                    ? envelope.correlationId() : MDC.get(CorrelationIds.MDC_KEY);
            if (correlationId != null) {
                props.setCorrelationId(correlationId);
                props.setHeader(MessagingConstants.HEADER_CORRELATION_ID, correlationId);
            }
            return message;
        };
    }
}
