package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.cuzdan.common.autoconfigure.CommonMessagingAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessagePostProcessor;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.annotation.Transactional;

class CommonMessagingAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class, DataSourceAutoConfiguration.class,
                    DataSourceTransactionManagerAutoConfiguration.class, TransactionAutoConfiguration.class,
                    CommonMessagingAutoConfiguration.class))
            .withPropertyValues("spring.application.name=group-service",
                    "spring.datasource.generate-unique-name=true");

    @Test
    void registersRelayIdempotencyAndListenerAdvice() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(IntegrationEventRelay.class);
            assertThat(context).hasSingleBean(IdempotentEventProcessor.class);
            SimpleRabbitListenerContainerFactory factory =
                    context.getBean("rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class);
            assertThat(factory.getAdviceChain()).isNotEmpty();
            assertThat(factory.getAdviceChain()[0]).isInstanceOf(CorrelationIdListenerAdvice.class);
        });
    }

    @Test
    void retryAdviceStaysInsideCorrelationAdvice() {
        runner.withPropertyValues("spring.rabbitmq.listener.simple.retry.enabled=true").run(context -> {
            SimpleRabbitListenerContainerFactory factory =
                    context.getBean("rabbitListenerContainerFactory", SimpleRabbitListenerContainerFactory.class);
            assertThat(factory.getAdviceChain()).hasSize(2);
            assertThat(factory.getAdviceChain()[0]).isInstanceOf(CorrelationIdListenerAdvice.class);
        });
    }

    @Test
    void publishingCanBeTurnedOff() {
        runner.withPropertyValues("cuzdan.messaging.publish-enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(IntegrationEventRelay.class));
    }

    @Test
    void inactiveWithoutAmqpOnClasspath() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(CommonMessagingAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("org.springframework.amqp"))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(IntegrationEventRelay.class);
                    assertThat(context).doesNotHaveBean(ListenerCorrelationPostProcessor.class);
                });
    }

    @Test
    void eventIsSentOnlyAfterCommit() {
        runner.withUserConfiguration(TxConfig.class).run(context -> {
            RabbitTemplate rabbit = context.getBean(RabbitTemplate.class);
            OrderService service = context.getBean(OrderService.class);

            try {
                service.saveThenFail();
            } catch (IllegalStateException expected) {
                // işlem geri alındı
            }
            verify(rabbit, never()).convertAndSend(any(String.class), any(String.class), any(Object.class),
                    any(MessagePostProcessor.class), any(CorrelationData.class));

            service.save();
            verify(rabbit).convertAndSend(eq("cuzdan.events"), eq(TestEvent.EVENT_TYPE), any(Object.class),
                    any(MessagePostProcessor.class), any(CorrelationData.class));
        });
    }

    @Test
    void eventOutsideTransactionIsSentImmediately() {
        runner.withUserConfiguration(TxConfig.class).run(context -> {
            context.publishEvent(new TestEvent(3L, "job"));
            verify(context.getBean(RabbitTemplate.class)).convertAndSend(eq("cuzdan.events"),
                    eq(TestEvent.EVENT_TYPE), any(Object.class), any(MessagePostProcessor.class),
                    any(CorrelationData.class));
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class TxConfig {

        @Bean
        RabbitTemplate rabbitTemplate() {
            return mock(RabbitTemplate.class);
        }

        @Bean
        OrderService orderService(ApplicationEventPublisher publisher) {
            return new OrderService(publisher);
        }
    }

    static class OrderService {

        private final ApplicationEventPublisher publisher;

        OrderService(ApplicationEventPublisher publisher) {
            this.publisher = publisher;
        }

        @Transactional
        public void save() {
            publisher.publishEvent(new TestEvent(1L, "ok"));
        }

        @Transactional
        public void saveThenFail() {
            publisher.publishEvent(new TestEvent(2L, "rolled back"));
            throw new IllegalStateException("rollback");
        }
    }
}
