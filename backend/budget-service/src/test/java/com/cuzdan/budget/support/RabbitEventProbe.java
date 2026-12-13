package com.cuzdan.budget.support;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.MessagingConstants;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.SmartMessageConverter;
import org.springframework.core.ParameterizedTypeReference;

/**
 * Testte servisin RabbitMQ'ya gerçekten ne yayınladığını görmek için: {@code cuzdan.events}'e verilen desenle
 * bağlı geçici bir kuyruk açar, mesajları servisin kendi JSON converter'ıyla zarf olarak okur.
 */
public final class RabbitEventProbe implements AutoCloseable {

    private static final ParameterizedTypeReference<EventEnvelope<Map<String, Object>>> ENVELOPE =
            new ParameterizedTypeReference<>() {
            };

    private final RabbitAdmin admin;
    private final RabbitTemplate template;
    private final String queue;

    private RabbitEventProbe(RabbitAdmin admin, RabbitTemplate template, String queue) {
        this.admin = admin;
        this.template = template;
        this.queue = queue;
    }

    public static RabbitEventProbe listen(RabbitAdmin admin, RabbitTemplate template, String bindingKey) {
        admin.declareExchange(new TopicExchange(MessagingConstants.EVENTS_EXCHANGE, true, false));
        // Adlı ve auto-delete OLMAYAN kuyruk: receive() her çağrıda tüketiciyi açıp kapatır, auto-delete kuyruk
        // ilk kapanışta silinirdi. Temizliği close() yapar.
        Queue queue = new Queue("test.probe." + UUID.randomUUID(), false, false, false);
        admin.declareQueue(queue);
        admin.declareBinding(new Binding(queue.getName(), Binding.DestinationType.QUEUE,
                MessagingConstants.EVENTS_EXCHANGE, bindingKey, null));
        return new RabbitEventProbe(admin, template, queue.getName());
    }

    /** Sıradaki mesaj (zarf + ham başlıklar); süre içinde gelmezse null. */
    public Received next(Duration timeout) {
        Message message = template.receive(queue, timeout.toMillis());
        if (message == null) {
            return null;
        }
        @SuppressWarnings("unchecked")
        EventEnvelope<Map<String, Object>> envelope = (EventEnvelope<Map<String, Object>>)
                ((SmartMessageConverter) template.getMessageConverter()).fromMessage(message, ENVELOPE);
        return new Received(envelope, message);
    }

    @Override
    public void close() {
        admin.deleteQueue(queue);
    }

    public record Received(EventEnvelope<Map<String, Object>> envelope, Message message) {

        public Object header(String name) {
            return message.getMessageProperties().getHeader(name);
        }
    }

}
