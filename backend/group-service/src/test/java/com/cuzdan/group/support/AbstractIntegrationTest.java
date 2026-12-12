package com.cuzdan.group.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.SQLException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * group-service entegrasyon testlerinin ortak tabanı: tüm uygulama Flyway şemasıyla birlikte Testcontainers
 * üzerindeki MySQL 8.4'e karşı açılır (ddl-auto=validate: entity'ler şemayla uyuşmazsa context hiç açılmaz).
 * Docker yoksa türeyen testler hata vermek yerine atlanır. Her testten sonra bütün tablolar boşaltılır.
 */
@SpringBootTest(properties = {
        "cuzdan.security.jwt-secret=integration-test-secret-at-least-32-bytes-long!!",
        "cuzdan.security.internal-api-key=test-internal-key",
        // .env olmayan bir makinede de yer tutucular çözülebilsin; gerçek değerleri @ServiceConnection verir
        "spring.datasource.password=unused",
        "eureka.client.enabled=false"
})
@Import(TestContainersConfig.class)
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractIntegrationTest {

    @Autowired
    protected JdbcTemplate jdbc;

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
