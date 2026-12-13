package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.autoconfigure.CommonMessagingAutoConfiguration;
import com.cuzdan.common.event.EventEnvelope;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.SmartMessageConverter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.ParameterizedTypeReference;
import tools.jackson.databind.json.JsonMapper;

class InferredTypeOnlyJavaTypeMapperTest {

    @SuppressWarnings("unchecked")
    private final SmartMessageConverter converter = (SmartMessageConverter) new CommonMessagingAutoConfiguration()
            .cuzdanJsonMessageConverter(new NoMapper());

    @Test
    void producerClassNameIsNotWrittenToHeaders() {
        Message message = converter.toMessage(new TestEvent(1L, "a"), new MessageProperties());

        assertThat(message.getMessageProperties().getHeaders()).doesNotContainKey("__TypeId__");
        assertThat(message.getMessageProperties().getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
    }

    @Test
    void withoutInferredTypeBodyBecomesMapAndHeaderClassIsIgnored() {
        MessageProperties props = new MessageProperties();
        props.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        // Başka servisin (ya da kötü niyetli birinin) yazdığı sınıf adı: yüklenmemeli
        props.setHeader("__TypeId__", "com.baska.servis.GizliSinif");
        Message message = new Message("{\"eventType\":\"x.y\",\"payload\":{\"id\":7}}".getBytes(StandardCharsets.UTF_8),
                props);

        Object body = converter.fromMessage(message);

        assertThat(body).isInstanceOf(Map.class);
        assertThat((Map<String, Object>) body).containsEntry("eventType", "x.y");
    }

    @Test
    void explicitTypeReferenceWins() {
        Message message = converter.toMessage(EventEnvelope.of("test.happened", "p", new TestEvent(3L, "b")),
                new MessageProperties());

        EventEnvelope<TestEvent> envelope = (EventEnvelope<TestEvent>) converter.fromMessage(message,
                new ParameterizedTypeReference<EventEnvelope<TestEvent>>() { });

        assertThat(envelope.payload()).isEqualTo(new TestEvent(3L, "b"));
    }

    /** JsonMapper bean'i yokken converter kendi varsayılanını kullanır. */
    private static final class NoMapper implements ObjectProvider<JsonMapper> {
        @Override
        public JsonMapper getObject(Object... args) {
            return null;
        }

        @Override
        public JsonMapper getIfAvailable() {
            return null;
        }

        @Override
        public JsonMapper getIfUnique() {
            return null;
        }

        @Override
        public JsonMapper getObject() {
            return null;
        }
    }
}
