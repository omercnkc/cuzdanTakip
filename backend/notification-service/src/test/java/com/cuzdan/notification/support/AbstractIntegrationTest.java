package com.cuzdan.notification.support;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.MessagingConstants;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * notification-service entegrasyon testlerinin ortak tabanı: uygulama Flyway şemasıyla Testcontainers MySQL'e ve
 * RabbitMQ'ya karşı açılır (ddl-auto=validate). Olaylar üreticilerin yazdığı biçimde (zarf + type başlığı) ana
 * exchange'e gönderilir; tüketici kuyruktan alıp işler. auth-service yerine {@link FakeAuthService} çalışır (S5).
 * Docker yoksa testler atlanır. Her testten sonra tablolar boşaltılır.
 */
@SpringBootTest(properties = {
        "cuzdan.security.jwt-secret=integration-test-secret-at-least-32-bytes-long!!",
        "cuzdan.security.internal-api-key=test-internal-key",
        "spring.datasource.password=unused",
        "eureka.client.enabled=false"
})
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    protected static final String CORRELATION_ID = "corr-notify-0001";

    /** Feign istemcisi Eureka yerine doğrudan bu adrese gider. */
    protected static final FakeAuthService authService = FakeAuthService.instance();

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected RabbitTemplate rabbitTemplate;

    @DynamicPropertySource
    static void authServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.auth-service.url", authService::baseUrl);
    }

    @AfterEach
    void cleanUp() {
        authService.reset();
        jdbc.update("DELETE FROM notifications");
        jdbc.update("DELETE FROM notification_preferences");
        jdbc.update("DELETE FROM processed_events");
    }

    protected UUID send(String type, Map<String, Object> payload) {
        UUID eventId = UUID.randomUUID();
        send(type, payload, eventId);
        return eventId;
    }

    protected void send(String type, Object payload, UUID eventId) {
        EventEnvelope<Object> envelope = new EventEnvelope<>(eventId, type, Instant.now(), "test-producer",
                CORRELATION_ID, payload);
        rabbitTemplate.convertAndSend(MessagingConstants.EVENTS_EXCHANGE, type, envelope, message -> {
            message.getMessageProperties().setType(type);
            message.getMessageProperties().setMessageId(eventId.toString());
            message.getMessageProperties().setHeader(MessagingConstants.HEADER_CORRELATION_ID, CORRELATION_ID);
            return message;
        });
    }

    protected static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("15 sn içinde beklenen duruma ulaşılmadı");
            }
            Thread.sleep(50);
        }
    }
}
