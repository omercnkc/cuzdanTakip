package com.cuzdan.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.service.AdminUserService;
import com.cuzdan.auth.support.AbstractIntegrationTest;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.messaging.MessagingConstants;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.AnonymousQueue;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Faz 7 admin uçları gerçek MySQL, Redis ve RabbitMQ ile (7.4): liste filtrelerinin ürettiği SQL (Türkçe
 * karşılaştırma, LIKE kaçışı, İstanbul gün sınırları), engellemenin oturumu gerçekten düşürmesi, son admin
 * kuralının eşzamanlı isteklerde satır kilidiyle korunması, duyurunun commit sonrası RabbitMQ'ya gitmesi.
 */
class AdminIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private AmqpAdmin amqpAdmin;
    @Autowired
    private RabbitTemplate rabbitTemplate;

    private List<String> listEmails(User admin, String query) throws Exception {
        MvcResult result = mvc.perform(get("/api/admin/users?" + query + "&sort=email,asc")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andReturn();
        String json = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> emails = new ArrayList<>();
        var matcher = java.util.regex.Pattern.compile("\"email\":\"([^\"]+)\"").matcher(json);
        while (matcher.find()) {
            emails.add(matcher.group(1));
        }
        return emails;
    }

    // ---------- liste filtreleri (gerçek SQL) ----------

    @Test
    void search_isTurkishCaseInsensitive_onNames_andCaseInsensitiveOnEmail() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);
        user("ayse@example.com", "Ayşe", "Yılmaz", Role.USER);
        user("ilker@example.com", "İlker", "Demir", Role.USER);

        assertThat(listEmails(admin, "search=YILMAZ")).containsExactly("ayse@example.com");
        assertThat(listEmails(admin, "search=ilker")).containsExactly("ilker@example.com");
        assertThat(listEmails(admin, "search=AYSE@EXAMPLE")).containsExactly("ayse@example.com");
    }

    @Test
    void search_treatsLikeWildcardsAsPlainText() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);
        user("a_b@example.com", "Ali", "Ak", Role.USER);
        user("axb@example.com", "Veli", "Ak", Role.USER);

        assertThat(listEmails(admin, "search=a_b")).containsExactly("a_b@example.com");
        assertThat(listEmails(admin, "search=%25")).isEmpty();
    }

    @Test
    void roleStatusAndRegistrationDateFilters_useIstanbulDayBoundaries() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);
        setCreatedAt(admin, Instant.parse("2026-01-01T00:00:00Z"));
        // İstanbul 1 Aralık 00:30 → dahil; İstanbul 30 Kasım 23:59 → hariç; İstanbul 31 Aralık 23:59 → dahil
        setCreatedAt(user("aralik-basi@example.com", Role.USER, UserStatus.ACTIVE), Instant.parse("2026-11-30T21:30:00Z"));
        setCreatedAt(user("kasim-sonu@example.com", Role.USER, UserStatus.ACTIVE), Instant.parse("2026-11-30T20:59:00Z"));
        setCreatedAt(user("aralik-sonu@example.com", Role.USER, UserStatus.BANNED), Instant.parse("2026-12-31T20:59:00Z"));
        setCreatedAt(user("ocak@example.com", Role.USER, UserStatus.ACTIVE), Instant.parse("2026-12-31T21:00:00Z"));

        assertThat(listEmails(admin, "registeredFrom=2026-12-01&registeredTo=2026-12-31"))
                .containsExactly("aralik-basi@example.com", "aralik-sonu@example.com");
        assertThat(listEmails(admin, "status=BANNED")).containsExactly("aralik-sonu@example.com");
        assertThat(listEmails(admin, "role=ADMIN")).containsExactly("admin@example.com");
    }

    @Test
    void registrations_countPerIstanbulMonth() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);
        setCreatedAt(user("u1@example.com", Role.USER, UserStatus.ACTIVE), Instant.now());

        mvc.perform(get("/api/admin/users/registrations?months=2").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].count").value(2)); // admin + u1 bu ay kayıtlı
    }

    // ---------- engelleme: oturum gerçekten düşer ----------

    @Test
    void ban_dropsSessionImmediately_andUnbanRestoresLogin() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);
        User ayse = user("ayse@example.com", "Ayşe", "Yılmaz", Role.USER);
        String loginBody = "{\"email\":\"ayse@example.com\",\"password\":\"" + PASSWORD + "\"}";
        Cookie refresh = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk())
                .andReturn().getResponse().getCookie("refreshToken");
        assertThat(refresh).isNotNull();

        mvc.perform(patch("/api/admin/users/" + ayse.getId() + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BANNED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BANNED"));

        // Gateway'in okuduğu işaret: TTL access token ömrünü (15 dk) geçmez
        Long ttl = redis.getExpire("auth:banned:" + ayse.getId(), TimeUnit.SECONDS);
        assertThat(ttl).isBetween(1L, 900L);
        // Elindeki refresh token silindi, yeniden giriş engelli
        mvc.perform(post("/api/auth/refresh").cookie(refresh)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("USER_BANNED"));

        mvc.perform(patch("/api/admin/users/" + ayse.getId() + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        assertThat(redis.hasKey("auth:banned:" + ayse.getId())).isFalse();
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(loginBody))
                .andExpect(status().isOk());
    }

    @Test
    void adminCannotBanSelf_overHttp() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);

        mvc.perform(patch("/api/admin/users/" + admin.getId() + "/status").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BANNED\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("ADMIN_CANNOT_CHANGE_OWN_STATUS"));
    }

    // ---------- son admin: eşzamanlı istekler ----------

    /**
     * İki admin aynı anda birbirinin rolünü kaldırır. Satır kilidi (SELECT ... FOR UPDATE) olmasa ikisi de "2 admin
     * var" görüp geçerdi ve sistem yöneticisiz kalırdı. Kilitle ikincisi birincinin commit'ini bekler ve reddedilir.
     */
    @Test
    void concurrentMutualDemotion_leavesExactlyOneActiveAdmin() throws Exception {
        User a = user("a@example.com", "Ada", "Bir", Role.ADMIN);
        User b = user("b@example.com", "Bora", "İki", Role.ADMIN);
        CountDownLatch start = new CountDownLatch(1);

        CompletableFuture<Throwable> aDemotesB = CompletableFuture.supplyAsync(() -> attempt(start, a.getId(), b.getId()));
        CompletableFuture<Throwable> bDemotesA = CompletableFuture.supplyAsync(() -> attempt(start, b.getId(), a.getId()));
        start.countDown();
        // Arrays.asList: başarılı denemenin sonucu null (List.of null kabul etmez)
        List<Throwable> outcomes = Arrays.asList(aDemotesB.get(30, TimeUnit.SECONDS), bDemotesA.get(30, TimeUnit.SECONDS));

        assertThat(outcomes).filteredOn(t -> t == null).hasSize(1);
        assertThat(outcomes).filteredOn(t -> t != null)
                .singleElement()
                .satisfies(t -> assertThat(((BaseException) t).getErrorCode()).isEqualTo(AuthErrorCode.LAST_ADMIN));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE role = 'ADMIN' AND status = 'ACTIVE'",
                Long.class)).isEqualTo(1L);
    }

    private Throwable attempt(CountDownLatch start, Long adminId, Long targetId) {
        try {
            start.await();
            adminUserService.changeRole(adminId, targetId, Role.USER);
            return null;
        } catch (Throwable t) {
            return t;
        }
    }

    // ---------- duyuru: kayıt + olay ----------

    @Test
    void announcement_isStored_andEventReachesExchangeAfterCommit() throws Exception {
        User admin = user("admin@example.com", "Zeynep", "Kaya", Role.ADMIN);
        Queue probe = new AnonymousQueue();
        amqpAdmin.declareQueue(probe);
        amqpAdmin.declareBinding(BindingBuilder.bind(probe)
                .to(new TopicExchange(MessagingConstants.EVENTS_EXCHANGE)).with("admin.announcement.created"));

        mvc.perform(post("/api/admin/announcements").header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Planlı bakım\",\"message\":\"Pazar 02:00-04:00 arası erişim olmayacak.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdByName").value("Zeynep Kaya"));

        Message message = rabbitTemplate.receive(probe.getName(), 10_000);
        assertThat(message).isNotNull();
        assertThat(message.getMessageProperties().getReceivedRoutingKey()).isEqualTo("admin.announcement.created");
        String body = new String(message.getBody(), StandardCharsets.UTF_8);
        Long id = jdbc.queryForObject("SELECT id FROM announcements", Long.class);
        assertThat(body).contains("\"announcementId\":" + id, "\"title\":\"Planlı bakım\"",
                "\"message\":\"Pazar 02:00-04:00 arası erişim olmayacak.\"");

        mvc.perform(get("/api/admin/announcements").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Planlı bakım"))
                .andExpect(jsonPath("$.totalElements").value(1));
        amqpAdmin.deleteQueue(probe.getName());
    }

    // ---------- yetki: gerçek zincir ----------

    @Test
    void userRole_cannotReachAnyAdminEndpoint() throws Exception {
        User ayse = user("ayse@example.com", "Ayşe", "Yılmaz", Role.USER);
        String token = bearer(ayse);

        for (String path : List.of("/api/admin/users", "/api/admin/users/" + ayse.getId(),
                "/api/admin/users/registrations", "/api/admin/dashboard", "/api/admin/announcements")) {
            mvc.perform(get(path).header("Authorization", token)).andExpect(status().isForbidden());
        }
    }
}
