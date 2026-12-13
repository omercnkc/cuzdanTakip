package com.cuzdan.common.messaging;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.aopalliance.aop.Advice;
import org.springframework.amqp.rabbit.config.AbstractRabbitListenerContainerFactory;
import org.springframework.beans.factory.config.BeanPostProcessor;

/**
 * Boot'un oluşturduğu (ve servislerin tanımlayabileceği) her listener container factory'nin advice zincirinin
 * EN BAŞINA {@link CorrelationIdListenerAdvice} ekler. Başa eklenmesi, 6.2'deki retry advice'ının da içeride
 * kalmasını, yani her denemenin log'unun aynı correlation id'yi taşımasını sağlar.
 */
public class ListenerCorrelationPostProcessor implements BeanPostProcessor {

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) {
        if (bean instanceof AbstractRabbitListenerContainerFactory<?> factory) {
            Advice[] existing = factory.getAdviceChain();
            List<Advice> chain = new ArrayList<>();
            chain.add(new CorrelationIdListenerAdvice());
            if (existing != null) {
                Arrays.stream(existing)
                        .filter(advice -> !(advice instanceof CorrelationIdListenerAdvice))
                        .forEach(chain::add);
            }
            factory.setAdviceChain(chain.toArray(Advice[]::new));
        }
        return bean;
    }
}
