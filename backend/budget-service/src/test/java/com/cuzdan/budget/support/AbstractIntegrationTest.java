package com.cuzdan.budget.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.common.security.JwtClaimNames;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Entegrasyon testlerinin ortak tabanı: tüm uygulama (gerçek güvenlik zinciri, Flyway şeması, Redis önbelleği)
 * Testcontainers üzerindeki MySQL 8.4 ve Redis 7 ile, group-service yerine {@link FakeGroupService} ile açılır.
 * İstekler MockMvc ile, auth-service'in ürettiği claim'lerle imzalanmış JWT taşıyarak gönderilir.
 *
 * <p>Docker yoksa bu sınıftan türeyen testler hata vermek yerine atlanır ({@code disabledWithoutDocker}).
 * Her testten sonra kullanıcı verisi silinir; yalnızca V2 ile gelen 12 sistem kategorisi kalır.
 */
@SpringBootTest(properties = {
        "cuzdan.security.jwt-secret=" + AbstractIntegrationTest.SECRET,
        "cuzdan.security.internal-api-key=test-internal-key",
        // .env olmayan bir makinede de yer tutucular çözülebilsin; gerçek değerleri @ServiceConnection verir
        "spring.datasource.password=unused",
        "spring.data.redis.password=",
        "eureka.client.enabled=false",
        // Cron'lar test sırasında kendiliğinden tetiklenip veriyi değiştirmesin; job'lar testlerde elle çağrılır
        "jobs.enabled=false",
        // Zaman aşımı testleri kısa sürsün (üretimde 2 sn)
        "spring.cloud.openfeign.client.config.group-service.read-timeout=500"
})
@AutoConfigureMockMvc
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    static final String SECRET = "integration-test-secret-at-least-32-bytes-long!!";

    /** V2__seed_system_categories.sql'deki kimlikler. */
    protected static final long SALARY = 1L;
    protected static final long GROCERY = 4L;
    protected static final long BILL = 5L;
    protected static final long RENT = 6L;
    protected static final long GROUP_EXPENSE = 11L;
    protected static final int SYSTEM_CATEGORY_COUNT = 12;

    /** group-service yerine geçen sahte sunucu; Feign istemcisi Eureka yerine doğrudan bu adrese gider. */
    protected static final FakeGroupService groupService = FakeGroupService.instance();

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    private StringRedisTemplate redis;
    @Autowired
    protected CircuitBreaker groupServiceCircuitBreaker;

    @DynamicPropertySource
    static void groupServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.group-service.url", groupService::baseUrl);
    }

    @AfterEach
    void cleanUp() {
        // FK sırası: bills.paid_transaction_id → transactions; dördü de categories'e bağlı
        jdbc.update("DELETE FROM bills");
        jdbc.update("DELETE FROM subscriptions");
        jdbc.update("DELETE FROM budgets");
        jdbc.update("DELETE FROM transactions");
        jdbc.update("DELETE FROM processed_events");
        jdbc.update("DELETE FROM categories WHERE user_id IS NOT NULL OR id > ?", SYSTEM_CATEGORY_COUNT);
        // Admin silme testleri kullanılan sistem kategorisini pasifleştirir; sonraki test 12 aktif kategori bekler
        jdbc.update("UPDATE categories SET active = TRUE WHERE user_id IS NULL");
        redis.execute(connection -> {
            connection.serverCommands().flushDb();
            return null;
        }, true);
        groupService.reset();
        groupServiceCircuitBreaker.reset();
    }

    protected static String bearer(long userId) {
        return bearer(userId, "USER");
    }

    protected static String bearer(long userId, String role) {
        Instant now = Instant.now();
        String jwt = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(JwtClaimNames.EMAIL, "kullanici" + userId + "@example.com")
                .claim(JwtClaimNames.ROLE, role)
                .id("jti-" + userId + "-" + now.toEpochMilli())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return "Bearer " + jwt;
    }

    /**
     * MySQL CHECK ihlali (hata 3819, SQLState HY000) Spring'in hata çevirisinde DataIntegrityViolationException'a
     * eşlenmez, UncategorizedSQLException olarak gelir. Bu yüzden MySQL hata kodu ve kısıt adı birlikte kontrol edilir:
     * böylece beklenen kısıtın devreye girdiği de doğrulanır.
     */
    protected static void assertCheckViolated(String constraint, ThrowingCallable insert) {
        assertThatThrownBy(insert)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getErrorCode()).isEqualTo(3819))
                .hasMessageContaining(constraint);
    }

    protected JsonNode json(String body) {
        return objectMapper.readTree(body);
    }

    protected String toJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }
}
