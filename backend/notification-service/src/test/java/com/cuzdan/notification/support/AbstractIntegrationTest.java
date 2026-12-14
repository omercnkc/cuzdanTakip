package com.cuzdan.notification.support;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.security.JwtClaimNames;
import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import com.cuzdan.common.messaging.MessagingConstants;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * notification-service entegrasyon testlerinin ortak tabanı: uygulama Flyway şemasıyla Testcontainers MySQL'e ve
 * RabbitMQ'ya karşı açılır (ddl-auto=validate). Olaylar üreticilerin yazdığı biçimde (zarf + type başlığı) ana
 * exchange'e gönderilir; tüketici kuyruktan alıp işler. auth-service yerine {@link FakeAuthService} çalışır (S5).
 * REST uçları MockMvc ile, imzalı JWT taşıyarak çağrılır. Docker yoksa testler atlanır. Her testten sonra tablolar
 * ve notif:* anahtarları boşaltılır.
 */
@SpringBootTest(properties = {
        "cuzdan.security.jwt-secret=" + AbstractIntegrationTest.SECRET,
        "cuzdan.security.internal-api-key=test-internal-key",
        "spring.datasource.password=unused",
        "spring.data.redis.password=",
        "eureka.client.enabled=false",
        // Cron'lar kurulmaz, job'lar testten doğrudan çağrılır; küçük parça boyutu parça döngüsünü de sınar
        "jobs.enabled=false",
        "jobs.notification-cleanup.batch-size=2",
        // E-posta açık: gönderilenler bellekteki GreenMail SMTP sunucusuna düşer
        "cuzdan.mail.enabled=true"
})
@AutoConfigureMockMvc
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    static final String SECRET = "integration-test-secret-at-least-32-bytes-long!!";
    protected static final String CORRELATION_ID = "corr-notify-0001";

    /** Feign istemcisi Eureka yerine doğrudan bu adrese gider. */
    protected static final FakeAuthService authService = FakeAuthService.instance();

    /** Bellekte çalışan gerçek SMTP sunucusu (boş bir porta açılır); JVM başına bir kez başlar. */
    protected static final GreenMail smtp = startSmtp();

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected RabbitTemplate rabbitTemplate;
    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected StringRedisTemplate redis;

    @DynamicPropertySource
    static void authServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.auth-service.url", authService::baseUrl);
        registry.add("spring.mail.port", () -> smtp.getSmtp().getPort());
    }

    @AfterEach
    void cleanUp() throws Exception {
        authService.reset();
        smtp.purgeEmailFromAllMailboxes();
        jdbc.update("DELETE FROM notifications");
        jdbc.update("DELETE FROM notification_preferences");
        jdbc.update("DELETE FROM processed_events");
        for (String pattern : new String[] {"notif:*", "job-lock:notification:*"}) {
            var keys = redis.keys(pattern);
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        }
    }

    private static GreenMail startSmtp() {
        GreenMail greenMail = new GreenMail(ServerSetupTest.SMTP.dynamicPort());
        greenMail.start();
        return greenMail;
    }

    /** Gateway'den geçmiş gibi imzalı access token; JwtAuthenticationFilter bunu CurrentUser'a çevirir. */
    protected static String bearer(long userId) {
        Instant now = Instant.now();
        String jwt = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(JwtClaimNames.EMAIL, "kullanici" + userId + "@example.com")
                .claim(JwtClaimNames.ROLE, "USER")
                .id("jti-" + userId + "-" + now.toEpochMilli())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return "Bearer " + jwt;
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
