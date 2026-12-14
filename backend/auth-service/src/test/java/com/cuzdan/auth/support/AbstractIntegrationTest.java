package com.cuzdan.auth.support;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.token.JwtTokenProvider;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * auth-service entegrasyon testlerinin ortak tabanı (Faz 7.4): uygulama Flyway şemasıyla gerçek MySQL'e, Redis'e ve
 * RabbitMQ'ya karşı açılır (ddl-auto=validate: entity eşlemeleri de böylece doğrulanır). REST uçları MockMvc ile,
 * auth-service'in kendi JwtTokenProvider'ının ürettiği token'larla çağrılır. Docker yoksa testler atlanır. Her
 * testten sonra tablolar ve auth:* anahtarları boşaltılır.
 */
@SpringBootTest(properties = {
        "cuzdan.security.jwt-secret=integration-test-secret-at-least-32-bytes-long!!",
        "cuzdan.security.internal-api-key=test-internal-key",
        "spring.datasource.password=unused",
        "spring.data.redis.password=",
        "eureka.client.enabled=false",
        // İlk admin seed'i kapalı: testler kendi kullanıcılarını oluşturur
        "cuzdan.admin.email=",
        "cuzdan.admin.password="
})
@AutoConfigureMockMvc
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    protected static final String PASSWORD = "parola123";

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected StringRedisTemplate redis;
    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected PasswordEncoder passwordEncoder;
    @Autowired
    protected JwtTokenProvider jwtTokenProvider;

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM announcements");
        jdbc.update("DELETE FROM users");
        var keys = redis.keys("auth:*");
        if (!keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    protected User user(String email, String firstName, String lastName, Role role) {
        return userRepository.save(User.create(email, passwordEncoder.encode(PASSWORD), firstName, lastName, role));
    }

    protected User user(String email, Role role, UserStatus status) {
        User user = User.create(email, passwordEncoder.encode(PASSWORD), "Ad", "Soyad", role);
        user.setStatus(status);
        return userRepository.save(user);
    }

    /**
     * Kayıt zamanını geriye almak için (auditing created_at'i "şimdi" yazar). Uygulama (Hibernate, jdbc.time_zone=UTC)
     * DATETIME kolonuna UTC duvar saatini yazar; aynısı burada LocalDateTime ile yapılır. java.sql.Timestamp verilseydi
     * sürücü JVM'in saat dilimine (Europe/Istanbul) çevirip 3 saat kaymış değer yazardı.
     */
    protected void setCreatedAt(User user, Instant createdAt) {
        jdbc.update("UPDATE users SET created_at = ? WHERE id = ?",
                LocalDateTime.ofInstant(createdAt, ZoneOffset.UTC), user.getId());
    }

    protected String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generate(user).value();
    }
}
