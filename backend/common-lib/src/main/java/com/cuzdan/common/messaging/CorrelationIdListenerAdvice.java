package com.cuzdan.common.messaging;

import com.cuzdan.common.web.CorrelationIds;
import java.util.List;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.slf4j.MDC;
import org.springframework.amqp.core.Message;

/**
 * Tüketici tarafında {@code CorrelationIdFilter}'ın karşılığı: mesaj işlenirken başlıktaki
 * {@code X-Correlation-Id}'yi MDC'ye koyar, iş bitince kaldırır. Böylece tüketicinin log satırları ve
 * tüketici içinden yapılan Feign çağrıları üreticideki HTTP isteğiyle aynı id'yi taşır.
 *
 * <p>Listener container'ın advice zincirine en dışa eklenir ({@link ListenerCorrelationPostProcessor});
 * yeniden deneme (retry) log'ları da aynı id'yle yazılır.
 */
public class CorrelationIdListenerAdvice implements MethodInterceptor {

    @Override
    public Object invoke(MethodInvocation invocation) throws Throwable {
        String previous = MDC.get(CorrelationIds.MDC_KEY);
        MDC.put(CorrelationIds.MDC_KEY, CorrelationIds.sanitizeOrNew(findCorrelationId(invocation.getArguments())));
        try {
            return invocation.proceed();
        } finally {
            if (previous != null) {
                MDC.put(CorrelationIds.MDC_KEY, previous);
            } else {
                MDC.remove(CorrelationIds.MDC_KEY);
            }
        }
    }

    /** Container'ın çağrısı (Channel, Message) ya da toplu dinleyicide (Channel, List&lt;Message&gt;) şeklindedir. */
    static String findCorrelationId(Object[] arguments) {
        for (Object argument : arguments) {
            if (argument instanceof Message message) {
                return correlationIdOf(message);
            }
            if (argument instanceof List<?> list && !list.isEmpty() && list.getFirst() instanceof Message first) {
                return correlationIdOf(first);
            }
        }
        return null;
    }

    private static String correlationIdOf(Message message) {
        Object header = message.getMessageProperties().getHeader(MessagingConstants.HEADER_CORRELATION_ID);
        return header != null ? header.toString() : message.getMessageProperties().getCorrelationId();
    }
}
