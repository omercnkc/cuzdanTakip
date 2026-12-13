package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cuzdan.common.web.CorrelationIds;
import com.rabbitmq.client.Channel;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

class CorrelationIdListenerAdviceTest {

    private final CorrelationIdListenerAdvice advice = new CorrelationIdListenerAdvice();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void putsHeaderIntoMdcWhileListenerRunsAndRemovesItAfter() throws Throwable {
        AtomicReference<String> seen = new AtomicReference<>();
        MethodInvocation invocation = invocation(new Object[]{mock(Channel.class), message("corr-1234-abcd")},
                seen);

        advice.invoke(invocation);

        assertThat(seen.get()).isEqualTo("corr-1234-abcd");
        assertThat(MDC.get(CorrelationIds.MDC_KEY)).isNull();
    }

    @Test
    void generatesNewIdWhenHeaderMissingOrUnsafe() throws Throwable {
        AtomicReference<String> seen = new AtomicReference<>();
        advice.invoke(invocation(new Object[]{mock(Channel.class), message("bad id\nINJECTED")}, seen));
        assertThat(seen.get()).isNotEqualTo("bad id\nINJECTED").matches("[0-9a-f-]{36}");

        advice.invoke(invocation(new Object[]{mock(Channel.class), message(null)}, seen));
        assertThat(seen.get()).matches("[0-9a-f-]{36}");
    }

    @Test
    void readsFirstMessageOfBatchAndRestoresPreviousValueOnError() throws Throwable {
        MDC.put(CorrelationIds.MDC_KEY, "outer-0000-id");
        AtomicReference<String> seen = new AtomicReference<>();
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getArguments()).thenReturn(new Object[]{mock(Channel.class),
                List.of(message("batch-1111-id"), message("other-2222-id"))});
        when(invocation.proceed()).thenAnswer(inv -> {
            seen.set(MDC.get(CorrelationIds.MDC_KEY));
            throw new IllegalStateException("listener failed");
        });

        assertThatThrownBy(() -> advice.invoke(invocation)).isInstanceOf(IllegalStateException.class);

        assertThat(seen.get()).isEqualTo("batch-1111-id");
        assertThat(MDC.get(CorrelationIds.MDC_KEY)).isEqualTo("outer-0000-id");
    }

    private static MethodInvocation invocation(Object[] args, AtomicReference<String> seen) throws Throwable {
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getArguments()).thenReturn(args);
        when(invocation.proceed()).thenAnswer(inv -> {
            seen.set(MDC.get(CorrelationIds.MDC_KEY));
            return null;
        });
        return invocation;
    }

    private static Message message(String correlationId) {
        MessageProperties props = new MessageProperties();
        if (correlationId != null) {
            props.setHeader(MessagingConstants.HEADER_CORRELATION_ID, correlationId);
        }
        return new Message(new byte[0], props);
    }
}
