package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.autoconfigure.CommonMessagingAutoConfiguration;
import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.web.CorrelationIds;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Gerçek RabbitMQ (Testcontainers) ile uçtan uca: yayın adaptörü → exchange → kuyruk → @RabbitListener.
 * Correlation id'nin başlıkta taşındığını ve aynı olayın iki kez gelince bir kez işlendiğini doğrular.
 * JSON converter ve topoloji burada test için elle kurulur; servislerdeki asıl hali 6.2'nin işi.
 */
@Testcontainers
class RabbitRoundTripIntegrationTest {

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer(DockerImageName.parse("rabbitmq:3-management"));

    private static final String QUEUE = "test.round-trip.queue";

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void envelopeTravelsWithCorrelationIdAndDuplicateIsProcessedOnce() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RabbitAutoConfiguration.class,
                        DataSourceAutoConfiguration.class, DataSourceTransactionManagerAutoConfiguration.class,
                        TransactionAutoConfiguration.class, CommonMessagingAutoConfiguration.class))
                .withUserConfiguration(TopologyAndListener.class)
                .withPropertyValues("spring.application.name=group-service",
                        "spring.datasource.generate-unique-name=true",
                        "spring.rabbitmq.host=" + RABBIT.getHost(),
                        "spring.rabbitmq.port=" + RABBIT.getAmqpPort(),
                        "spring.rabbitmq.username=" + RABBIT.getAdminUsername(),
                        "spring.rabbitmq.password=" + RABBIT.getAdminPassword())
                .run(context -> {
                    Listener listener = context.getBean(Listener.class);

                    // 1) HTTP isteği içindeymiş gibi: MDC'de correlation id varken olay yayınlanır
                    MDC.put(CorrelationIds.MDC_KEY, "req-1234-abcd");
                    context.publishEvent(new TestEvent(42L, "merhaba"));
                    MDC.clear();

                    awaitTrue(() -> listener.handled.size() == 1);
                    EventEnvelope<TestEvent> received = listener.handled.getFirst();
                    assertThat(received.payload()).isEqualTo(new TestEvent(42L, "merhaba"));
                    assertThat(received.eventType()).isEqualTo(TestEvent.EVENT_TYPE);
                    assertThat(received.producer()).isEqualTo("group-service");
                    assertThat(received.correlationId()).isEqualTo("req-1234-abcd");
                    // Tüketici thread'inin MDC'si başlıktan dolduruldu
                    assertThat(listener.mdcSeen.getFirst()).isEqualTo("req-1234-abcd");

                    // 2) Aynı olay (aynı eventId) yeniden teslim edilir: tüketiciye gelir ama iş yapılmaz
                    context.getBean(RabbitTemplate.class).convertAndSend(MessagingConstants.EVENTS_EXCHANGE,
                            TestEvent.EVENT_TYPE, received, message -> {
                                message.getMessageProperties().setHeader(
                                        MessagingConstants.HEADER_CORRELATION_ID, "req-1234-abcd");
                                return message;
                            });
                    awaitTrue(() -> listener.deliveries.get() == 2);
                    assertThat(listener.handled).hasSize(1);
                    assertThat(new JdbcTemplate(context.getBean(DataSource.class))
                            .queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class)).isEqualTo(1);
                });
    }

    private static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("15 sn içinde beklenen duruma ulaşılmadı");
            }
            Thread.sleep(50);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class TopologyAndListener {

        @Bean
        TopicExchange eventsExchange() {
            return new TopicExchange(MessagingConstants.EVENTS_EXCHANGE);
        }

        @Bean
        Queue roundTripQueue() {
            return new Queue(QUEUE);
        }

        @Bean
        Binding roundTripBinding(Queue roundTripQueue, TopicExchange eventsExchange) {
            return BindingBuilder.bind(roundTripQueue).to(eventsExchange).with("test.#");
        }

        @Bean
        MessageConverter jsonMessageConverter() {
            return new JacksonJsonMessageConverter();
        }

        @Bean
        Listener listener(DataSource dataSource, IdempotentEventProcessor idempotent) {
            new JdbcTemplate(dataSource).execute("CREATE TABLE processed_events (event_id VARCHAR(36) NOT NULL, "
                    + "processed_at TIMESTAMP(6) NOT NULL, PRIMARY KEY (event_id))");
            return new Listener(idempotent);
        }
    }

    static class Listener {

        final AtomicInteger deliveries = new AtomicInteger();
        final List<EventEnvelope<TestEvent>> handled = new CopyOnWriteArrayList<>();
        final List<String> mdcSeen = new CopyOnWriteArrayList<>();
        private final IdempotentEventProcessor idempotent;

        Listener(IdempotentEventProcessor idempotent) {
            this.idempotent = idempotent;
        }

        @RabbitListener(queues = QUEUE)
        public void on(EventEnvelope<TestEvent> envelope) {
            try {
                idempotent.process(envelope, () -> {
                    handled.add(envelope);
                    mdcSeen.add(MDC.get(CorrelationIds.MDC_KEY));
                });
            } finally {
                deliveries.incrementAndGet();
            }
        }
    }
}
