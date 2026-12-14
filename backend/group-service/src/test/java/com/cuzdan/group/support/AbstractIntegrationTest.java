package com.cuzdan.group.support;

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

/**
 * group-service entegrasyon testlerinin ortak tabanı: tüm uygulama Flyway şemasıyla birlikte Testcontainers
 * üzerindeki MySQL 8.4'e karşı açılır (ddl-auto=validate: entity'ler şemayla uyuşmazsa context hiç açılmaz).
 * İstekler MockMvc ile, auth-service'in ürettiği claim'lerle imzalanmış JWT taşıyarak gönderilir.
 * Docker yoksa türeyen testler hata vermek yerine atlanır. Her testten sonra bütün tablolar boşaltılır.
 */
@SpringBootTest(properties = {
        "cuzdan.security.jwt-secret=" + AbstractIntegrationTest.SECRET,
        "cuzdan.security.internal-api-key=test-internal-key",
        // .env olmayan bir makinede de yer tutucular çözülebilsin; gerçek değerleri @ServiceConnection verir
        "spring.datasource.password=unused",
        "spring.data.redis.password=",
        // Hata senaryoları hızlı bitsin: 500 ms zaman aşımı, denemeler arası 10 ms; devre testte kendiliğinden kapanmasın
        "spring.cloud.openfeign.client.config.auth-service.read-timeout=500",
        "cuzdan.clients.auth.retry-wait=10ms",
        "cuzdan.clients.auth.wait-in-open-state=10m",
        "eureka.client.enabled=false",
        // Cron'lar kurulmaz; job'lar testten doğrudan çağrılır
        "jobs.enabled=false"
})
@AutoConfigureMockMvc
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    static final String SECRET = "integration-test-secret-at-least-32-bytes-long!!";

    /** auth-service yerine geçen sahte sunucu; Feign istemcisi Eureka yerine doğrudan bu adrese gider. */
    protected static final FakeAuthService authService = FakeAuthService.instance();

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected StringRedisTemplate redis;
    @Autowired
    protected CircuitBreaker authServiceCircuitBreaker;

    @DynamicPropertySource
    static void authServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.auth-service.url", authService::baseUrl);
    }

    @AfterEach
    void cleanUp() {
        // FK sırası: paylar → harcamalar; üye, davet, ödeme → gruplar
        jdbc.update("DELETE FROM expense_shares");
        jdbc.update("DELETE FROM group_expenses");
        jdbc.update("DELETE FROM settlements");
        jdbc.update("DELETE FROM group_invitations");
        jdbc.update("DELETE FROM group_members");
        jdbc.update("DELETE FROM expense_groups");
        jdbc.update("DELETE FROM processed_events");
        for (String pattern : new String[] {"group:*", "job-lock:group:*"}) {
            var keys = redis.keys(pattern);
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        }
        authService.reset();
        authServiceCircuitBreaker.reset();
    }

    /** Gateway'den geçmiş gibi imzalı access token; JwtAuthenticationFilter bunu CurrentUser'a çevirir. */
    protected static String bearer(long userId) {
        return bearer(userId, "USER");
    }

    /** Sistem rolüyle (ör. ADMIN, Faz 7.4): admin'in gruplarda özel yetkisi olmadığını sınamak için. */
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
     * MySQL CHECK ihlali (hata 3819) Spring'in hata çevirisinde DataIntegrityViolationException'a eşlenmez,
     * UncategorizedSQLException olarak gelir. MySQL hata kodu ve kısıt adı birlikte kontrol edilir: böylece
     * beklenen kısıtın devreye girdiği de doğrulanır.
     */
    protected static void assertCheckViolated(String constraint, ThrowingCallable insert) {
        assertThatThrownBy(insert)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getErrorCode()).isEqualTo(3819))
                .hasMessageContaining(constraint);
    }

    /** Unique ihlali (hata 1062, "Duplicate entry ... for key 'tablo.kısıt'"). */
    protected static void assertUniqueViolated(String constraint, ThrowingCallable insert) {
        assertThatThrownBy(insert)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getErrorCode()).isEqualTo(1062))
                .hasMessageContaining(constraint);
    }
}
