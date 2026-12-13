package com.cuzdan.common.messaging;

/**
 * Servis dışına (RabbitMQ'ya) çıkacak olayların işareti. İş kodu olayı her zamanki gibi
 * {@code ApplicationEventPublisher.publishEvent(...)} ile yayınlar; bu arayüzü uygulayan olayları
 * {@link IntegrationEventRelay} commit sonrası zarfa koyup {@code cuzdan.events} exchange'ine gönderir.
 *
 * <p>Olay kayıtları (record) zaten {@code EVENT_TYPE} sabiti taşıdığı için uygulama genelde tek satırdır:
 * <pre>
 * public record UserDeactivatedEvent(Long userId) implements IntegrationEvent {
 *     public static final String EVENT_TYPE = "user.deactivated";
 *     public String eventType() { return EVENT_TYPE; }
 * }
 * </pre>
 */
public interface IntegrationEvent {

    /** Olay tipi; routing key olarak da kullanılır, ör. {@code group.expense.created}. */
    String eventType();
}
