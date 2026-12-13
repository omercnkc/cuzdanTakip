package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.web.CorrelationIds;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class IntegrationEventRelayTest {

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final IntegrationEventRelay relay = new IntegrationEventRelay(rabbitTemplate, "cuzdan.events",
            "group-service");

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void sendsEnvelopeToExchangeWithEventTypeAsRoutingKey() {
        MDC.put(CorrelationIds.MDC_KEY, "corr-1234-abcd");
        TestEvent event = new TestEvent(7L, "x");

        EventEnvelope<IntegrationEvent> envelope = relay.publish(event);

        ArgumentCaptor<Object> body = ArgumentCaptor.forClass(Object.class);
        ArgumentCaptor<CorrelationData> confirm = ArgumentCaptor.forClass(CorrelationData.class);
        verify(rabbitTemplate).convertAndSend(eq("cuzdan.events"), eq("test.happened"), body.capture(),
                any(MessagePostProcessor.class), confirm.capture());
        assertThat(body.getValue()).isSameAs(envelope);
        assertThat(envelope.eventType()).isEqualTo("test.happened");
        assertThat(envelope.producer()).isEqualTo("group-service");
        assertThat(envelope.correlationId()).isEqualTo("corr-1234-abcd");
        assertThat(envelope.payload()).isEqualTo(event);
        assertThat(envelope.eventId()).isNotNull();
        assertThat(envelope.occurredAt()).isNotNull();
        // Publisher confirm, eventId ile eşleşir
        assertThat(confirm.getValue().getId()).isEqualTo(envelope.eventId().toString());
    }

    @Test
    void setsCorrelationAndMetadataHeaders() throws Exception {
        MDC.put(CorrelationIds.MDC_KEY, "corr-1234-abcd");
        EventEnvelope<IntegrationEvent> envelope = relay.publish(new TestEvent(1L, "y"));

        MessageProperties props = applyPostProcessor();

        assertThat(props.getHeader(MessagingConstants.HEADER_CORRELATION_ID).toString())
                .isEqualTo("corr-1234-abcd");
        assertThat(props.getCorrelationId()).isEqualTo("corr-1234-abcd");
        assertThat(props.getMessageId()).isEqualTo(envelope.eventId().toString());
        assertThat(props.getType()).isEqualTo("test.happened");
        assertThat(props.getAppId()).isEqualTo("group-service");
        assertThat(props.getHeader(MessagingConstants.HEADER_PRODUCER).toString()).isEqualTo("group-service");
        assertThat(props.getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
    }

    @Test
    void omitsCorrelationHeaderWhenThereIsNone() throws Exception {
        EventEnvelope<IntegrationEvent> envelope = relay.publish(new TestEvent(1L, "z"));

        MessageProperties props = applyPostProcessor();

        assertThat(envelope.correlationId()).isNull();
        assertThat(props.getHeaders()).doesNotContainKey(MessagingConstants.HEADER_CORRELATION_ID);
    }

    @Test
    void brokerFailureIsLoggedNotThrown() {
        doThrow(new AmqpConnectException(new java.net.ConnectException("refused"))).when(rabbitTemplate)
                .convertAndSend(anyString(), anyString(), any(Object.class), any(MessagePostProcessor.class),
                        any(CorrelationData.class));

        // Commit çoktan oldu: hata iş koduna (ve HTTP yanıtına) taşınmamalı
        assertThatCode(() -> relay.publish(new TestEvent(1L, "q"))).doesNotThrowAnyException();
    }

    private MessageProperties applyPostProcessor() throws Exception {
        ArgumentCaptor<MessagePostProcessor> mpp = ArgumentCaptor.forClass(MessagePostProcessor.class);
        verify(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), mpp.capture(),
                any(CorrelationData.class));
        Message message = new Message(new byte[0], new MessageProperties());
        return mpp.getValue().postProcessMessage(message).getMessageProperties();
    }
}
