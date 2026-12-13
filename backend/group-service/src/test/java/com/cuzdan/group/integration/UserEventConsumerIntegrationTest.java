package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.common.event.EventEnvelope;
import com.cuzdan.common.messaging.MessagingConstants;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * 6.5 uçtan uca: test auth-service yerine gerçek RabbitMQ'ya (Testcontainers) {@code user.updated} /
 * {@code user.deactivated} gönderir; group-service tüketicisi üyelikleri günceller. Sahte auth-service'teki
 * kullanıcılar: A (1), B (2), C (3), D (4); e-postalar kullanici{id}@example.com, adlar "Ad{id} Soyad{id}".
 */
class UserEventConsumerIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;

    @Autowired
    private RabbitTemplate rabbitTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void userUpdatedRefreshesNameAndEmailOnEveryMembershipAndEvictsCache() throws Exception {
        long home = group(A, "Ev", B);
        long trip = group(A, "Tatil", B);
        as(B, post("/api/groups/" + trip + "/leave"), null).andExpect(status().isNoContent());   // LEFT üyelik
        redis.opsForValue().set("group:user-info:" + B, "{\"id\":2}");

        send("user.updated", Map.of("userId", B, "email", "yeni.b@example.com", "firstName", "Burak",
                "lastName", "Yılmaz"));

        await(() -> count("display_name = 'Burak Yılmaz' AND email = 'yeni.b@example.com' AND user_id = " + B) == 2);
        assertThat(redis.hasKey("group:user-info:" + B)).isFalse();
        as(A, get("/api/groups/" + home + "/members"), null)
                .andExpect(jsonPath("$[?(@.userId == 2)].displayName").value(Matchers.contains("Burak Yılmaz")));
        // Diğer üyelere dokunulmaz
        assertThat(count("user_id = " + A + " AND display_name = 'Ad1 Soyad1'")).isEqualTo(2);
    }

    @Test
    void deactivatedMemberBecomesPassiveAndOwnerKeepsGroup() throws Exception {
        long home = group(A, "Ev", B, C);

        send("user.deactivated", Map.of("userId", C));

        await(() -> count("user_id = " + C + " AND status = 'USER_PASSIVE'") == 1);
        assertThat(ownerOf(home)).isEqualTo(A);
        as(A, get("/api/groups/" + home), null).andExpect(jsonPath("$.memberCount").value(2));
    }

    @Test
    void deactivatedOwnerHandsGroupToOldestActiveMember() throws Exception {
        long home = group(A, "Ev", C, B);   // C, B'den önce katıldı

        send("user.deactivated", Map.of("userId", A));

        await(() -> ownerOf(home) == C);
        assertThat(jdbc.queryForObject("SELECT CONCAT(role, '/', status) FROM group_members WHERE group_id = ? AND user_id = ?",
                String.class, home, A)).isEqualTo("MEMBER/USER_PASSIVE");
        assertThat(jdbc.queryForObject("SELECT role FROM group_members WHERE group_id = ? AND user_id = ?",
                String.class, home, C)).isEqualTo("OWNER");
        assertThat(jdbc.queryForObject("SELECT status FROM expense_groups WHERE id = ?", String.class, home))
                .isEqualTo("ACTIVE");
        // Yeni sahip davet kodunu görür, OWNER işlemlerini yapabilir
        as(C, get("/api/groups/" + home), null).andExpect(jsonPath("$.inviteCode").isNotEmpty());
        as(C, post("/api/groups/" + home + "/invitations"), "{\"email\":\"kullanici4@example.com\"}")
                .andExpect(status().isCreated());
    }

    @Test
    void deactivatedSoleOwnerArchivesGroupAndCancelsInvitations() throws Exception {
        long solo = group(A, "Tek");
        as(A, post("/api/groups/" + solo + "/invitations"), "{\"email\":\"kullanici4@example.com\"}")
                .andExpect(status().isCreated());

        send("user.deactivated", Map.of("userId", A));

        await(() -> "ARCHIVED".equals(jdbc.queryForObject("SELECT status FROM expense_groups WHERE id = ?",
                String.class, solo)));
        assertThat(jdbc.queryForObject("SELECT status FROM group_invitations WHERE group_id = ?", String.class, solo))
                .isEqualTo("CANCELLED");
        assertThat(count("user_id = " + A + " AND status = 'USER_PASSIVE'")).isEqualTo(1);
    }

    @Test
    void pendingInvitationsToTheClosedAccountAreCancelledAndEventIsProcessedOnce() throws Exception {
        long home = group(A, "Ev", B);
        as(A, post("/api/groups/" + home + "/invitations"), "{\"email\":\"kullanici4@example.com\"}")
                .andExpect(status().isCreated());
        UUID eventId = UUID.randomUUID();

        send("user.deactivated", Map.of("userId", D), eventId);
        send("user.deactivated", Map.of("userId", D), eventId);
        send("user.updated", Map.of("userId", B, "email", "kullanici2@example.com", "firstName", "Son",
                "lastName", "Mesaj"));   // sıra işareti: bu işlendiyse öncekiler de işlendi

        await(() -> count("display_name = 'Son Mesaj'") == 1);
        assertThat(jdbc.queryForObject("SELECT status FROM group_invitations WHERE group_id = ?", String.class, home))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class)).isEqualTo(2);
    }

    // ---- yardımcılar ----

    /** owner grubu kurar, diğerleri sırayla kodla katılır (her katılma ayrı an: joined_at sırası belli). */
    private long group(long owner, String name, long... members) throws Exception {
        long id = objectMapper.readTree(as(owner, post("/api/groups"), "{\"name\":\"" + name + "\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("id").asLong();
        String code = jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, id);
        for (long member : members) {
            Thread.sleep(5);
            as(member, post("/api/groups/join"), "{\"inviteCode\":\"" + code + "\"}").andExpect(status().isOk());
        }
        return id;
    }

    private void send(String type, Map<String, Object> payload) {
        send(type, payload, UUID.randomUUID());
    }

    private void send(String type, Map<String, Object> payload, UUID eventId) {
        rabbitTemplate.convertAndSend(MessagingConstants.EVENTS_EXCHANGE, type,
                new EventEnvelope<>(eventId, type, Instant.now(), "auth-service", "corr-user-0001", payload),
                message -> {
                    message.getMessageProperties().setType(type);
                    message.getMessageProperties().setMessageId(eventId.toString());
                    return message;
                });
    }

    private int count(String condition) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM group_members WHERE " + condition, Integer.class);
    }

    private long ownerOf(long groupId) {
        return jdbc.queryForObject("SELECT owner_id FROM expense_groups WHERE id = ?", Long.class, groupId);
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String json) throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, bearer(userId));
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }

    private static void await(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(15).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("15 sn içinde beklenen duruma ulaşılmadı");
            }
            Thread.sleep(50);
        }
    }
}
