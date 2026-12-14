package com.cuzdan.auth.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.cuzdan.auth.config.StatsClientConfig;
import com.cuzdan.auth.dto.response.AdminDashboardResponse;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.service.AdminDashboardService;
import com.cuzdan.common.autoconfigure.CommonFeignAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonJwtAutoConfiguration;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Gerçek Feign istemcileri (HTTP) ve sahte budget/group-service ile S6/S7: JSON çözümü, internal anahtar başlığı,
 * ayrı contextId ile iki group-service istemcisinin yan yana çalışması ve hata/zaman aşımında fallback (null alanlar).
 */
@SpringBootTest(classes = {StatsClientConfig.class, AdminDashboardService.class,
        StatsClientIntegrationTest.Beans.class}, properties = {
        "cuzdan.security.jwt-secret=test-secret-that-is-at-least-32-bytes-long-for-hs256!",
        "cuzdan.security.internal-api-key=test-internal-key",
        "spring.cloud.openfeign.client.config.budget-service.read-timeout=500",
        "spring.cloud.openfeign.client.config.group-stats.read-timeout=500"
})
@ImportAutoConfiguration({JacksonAutoConfiguration.class, HttpMessageConvertersAutoConfiguration.class,
        FeignAutoConfiguration.class, CommonJwtAutoConfiguration.class, CommonFeignAutoConfiguration.class})
class StatsClientIntegrationTest {

    private static final Stub budget = new Stub();
    private static final Stub group = new Stub();

    @TestConfiguration
    static class Beans {
        @Bean
        UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    @Autowired
    private AdminDashboardService dashboard;

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.budget-service.url", budget::baseUrl);
        registry.add("spring.cloud.openfeign.client.config.group-stats.url", group::baseUrl);
    }

    @AfterEach
    void reset() {
        budget.reset();
        group.reset();
    }

    @Test
    void ikiServisDeYanitVerirse_sayilarPanelde_internalAnahtarTasinir() {
        budget.respond(200, "{\"totalTransactions\":1520,\"totalSubscriptions\":43,\"monthlyVolume\":210}");
        group.respond(200, "{\"totalGroups\":12,\"activeGroups\":9,\"totalGroupExpenses\":300}");

        AdminDashboardResponse response = dashboard.dashboard();

        assertThat(response.budget()).isEqualTo(new AdminDashboardResponse.Budget(1520L, 43L, 210L));
        assertThat(response.groups()).isEqualTo(new AdminDashboardResponse.Groups(12L, 9L, 300L));
        assertThat(budget.lastPath).isEqualTo("/internal/stats");
        assertThat(group.lastPath).isEqualTo("/internal/stats");
        assertThat(budget.lastHeaders).containsEntry("x-internal-api-key", "test-internal-key");
    }

    @Test
    void budgetHataVerirse_yalnizcaBudgetBolumuNull() {
        budget.respond(503, null);
        group.respond(200, "{\"totalGroups\":12,\"activeGroups\":9,\"totalGroupExpenses\":300}");

        AdminDashboardResponse response = dashboard.dashboard();

        assertThat(response.budget()).isEqualTo(new AdminDashboardResponse.Budget(null, null, null));
        assertThat(response.groups().total()).isEqualTo(12L);
        assertThat(response.users()).isNotNull();
    }

    @Test
    void groupZamanAsiminaUgrarsa_groupBolumuNull() {
        budget.respond(200, "{\"totalTransactions\":1,\"totalSubscriptions\":0,\"monthlyVolume\":1}");
        group.respond(200, "{\"totalGroups\":1,\"activeGroups\":1,\"totalGroupExpenses\":1}");
        group.delayMillis = 1500;

        AdminDashboardResponse response = dashboard.dashboard();

        assertThat(response.groups()).isEqualTo(new AdminDashboardResponse.Groups(null, null, null));
        assertThat(response.budget().totalTransactions()).isEqualTo(1L);
    }

    /** /internal/stats'a sabit yanıt veren küçük HTTP sunucusu (JDK HttpServer). */
    static final class Stub {
        private final HttpServer server;
        private volatile int status = 200;
        private volatile String body = "{}";
        volatile long delayMillis;
        volatile String lastPath;
        volatile Map<String, String> lastHeaders = Map.of();

        Stub() {
            try {
                server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            server.createContext("/", exchange -> {
                lastPath = exchange.getRequestURI().getPath();
                Map<String, String> headers = new ConcurrentHashMap<>();
                exchange.getRequestHeaders().forEach((k, v) -> headers.put(k.toLowerCase(), v.getFirst()));
                lastHeaders = headers;
                try {
                    Thread.sleep(delayMillis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                byte[] bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
                if (bytes.length > 0) {
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(bytes);
                    }
                }
                exchange.close();
            });
            server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
            server.start();
        }

        String baseUrl() {
            return "http://localhost:" + server.getAddress().getPort();
        }

        void respond(int status, String body) {
            this.status = status;
            this.body = body;
        }

        void reset() {
            status = 200;
            body = "{}";
            delayMillis = 0;
            lastPath = null;
            lastHeaders = Map.of();
        }
    }
}
