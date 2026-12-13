package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.event.GroupMemberInvitedEvent;
import com.cuzdan.group.event.GroupMemberJoinedEvent;
import com.cuzdan.group.job.InvitationExpiryJob;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * Davetler ve kod ile katılma (5.5). A (1) grubun sahibi; B (2) kayıtlı kullanıcı; 9 davet anında kayıtsız olup
 * sonradan kayıt olan kullanıcı; C (3) ilgisiz biri. E-postalar sahte auth-service'teki kullanici{id}@example.com.
 */
@RecordApplicationEvents
class InvitationIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long LATE = 9L;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private InvitationExpiryJob expiryJob;
    @Autowired
    private ApplicationEvents events;

    private long groupId;

    @BeforeEach
    void createGroup() throws Exception {
        groupId = id(as(A, post("/api/groups"), "{\"name\":\"Ev\"}").andExpect(status().isCreated()));
    }

    // ---------- davet gönderme ----------

    @Test
    void kayitliKullaniciyaDavet_epostaNormalizeEdilir_olayYayinlanir() throws Exception {
        long inv = id(as(A, post(invitations()), "{\"email\":\"  Kullanici2@Example.COM \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.inviteeEmail").value("kullanici2@example.com"))
                .andExpect(jsonPath("$.registered").value(true))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.groupName").value("Ev"))
                .andExpect(jsonPath("$.inviterName").value("Ad1 Soyad1")));

        Map<String, Object> row = jdbc.queryForMap("SELECT invitee_user_id, inviter_id, expires_at, created_at "
                + "FROM group_invitations WHERE id = ?", inv);
        assertThat(row).containsEntry("invitee_user_id", B).containsEntry("inviter_id", A);
        // MySQL sürücüsü DATETIME'ı LocalDateTime olarak döner (ikisi de UTC)
        Duration ttl = Duration.between((LocalDateTime) row.get("created_at"), (LocalDateTime) row.get("expires_at"));
        assertThat(ttl).isBetween(Duration.ofDays(7).minusSeconds(5), Duration.ofDays(7).plusSeconds(5));
        assertThat(events.stream(GroupMemberInvitedEvent.class))
                .singleElement()
                .satisfies(e -> assertThat(e.inviteeUserId()).isEqualTo(B));
    }

    @Test
    void davetKurallari() throws Exception {
        addMemberViaCode(B);
        expectError(as(B, post(invitations()), "{\"email\":\"kullanici3@example.com\"}"), 403, "GROUP_OWNER_REQUIRED");
        expectError(as(A, post(invitations()), "{\"email\":\"kullanici1@example.com\"}"), 409, "GROUP_ALREADY_MEMBER");
        expectError(as(A, post(invitations()), "{\"email\":\"kullanici2@example.com\"}"), 409, "GROUP_ALREADY_MEMBER");
        as(A, post(invitations()), "{\"email\":\"yeni@example.com\"}").andExpect(status().isCreated());
        expectError(as(A, post(invitations()), "{\"email\":\"YENI@example.com\"}"), 409, "INVITATION_ALREADY_PENDING");
        as(A, post(invitations()), "{\"email\":\"gecersiz\"}").andExpect(status().isBadRequest());
    }

    @Test
    void suresiGecmisBekleyenDavetYenisininOnundeEngelOlmaz() throws Exception {
        long old = invite("yeni@example.com");
        expireInDb(old);

        long fresh = invite("yeni@example.com");
        assertThat(fresh).isNotEqualTo(old);
        assertThat(invitationStatus(old)).isEqualTo("EXPIRED");
    }

    @Test
    void authKapaliykenDavetYineOlusur() throws Exception {
        authService.failWith(503, null);

        as(A, post(invitations()), "{\"email\":\"kullanici2@example.com\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registered").value(false));
    }

    // ---------- listeler ----------

    @Test
    void grubunBekleyenDavetleriYalnizcaOwnera_davetlerimYalnizcaDavetEdilene() throws Exception {
        invite("kullanici2@example.com");
        long expired = invite("kullanici3@example.com");
        expireInDb(expired);

        as(A, get(invitations())).andExpect(jsonPath("$.length()").value(2));
        as(B, get("/api/invitations/me"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].groupName").value("Ev"))
                .andExpect(jsonPath("$[0].inviterName").value("Ad1 Soyad1"));
        as(C, get("/api/invitations/me")).andExpect(jsonPath("$.length()").value(0)); // süresi dolmuş görünmez
        expectError(as(B, get(invitations())), 403, "GROUP_NOT_MEMBER");
    }

    // ---------- kabul / ret ----------

    @Test
    void kabulEdenUyeOlur_davetIkinciKezYanitlanamaz_baskasiKabulEdemez() throws Exception {
        long inv = invite("kullanici2@example.com");

        expectError(as(C, post(accept(inv))), 404, "INVITATION_NOT_FOUND");
        as(B, post(accept(inv)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(groupId))
                .andExpect(jsonPath("$.myRole").value("MEMBER"))
                .andExpect(jsonPath("$.memberCount").value(2))
                .andExpect(jsonPath("$.inviteCode").doesNotExist());

        assertThat(jdbc.queryForMap("SELECT status, responded_at IS NOT NULL AS responded FROM group_invitations "
                + "WHERE id = ?", inv)).containsEntry("status", "ACCEPTED").containsEntry("responded", 1L);
        assertThat(jdbc.queryForObject("SELECT display_name FROM group_members WHERE user_id = ?", String.class, B))
                .isEqualTo("Ad2 Soyad2");
        assertThat(events.stream(GroupMemberJoinedEvent.class)).singleElement()
                .satisfies(e -> {
                    assertThat(e.via()).isEqualTo("INVITATION");
                    assertThat(e.memberIds()).containsExactly(A); // katılan hariç aktif üyeler
                });
        expectError(as(B, post(accept(inv))), 409, "INVITATION_NOT_PENDING");
    }

    @Test
    void kayitsizEpostayaGidenDavetKayittanSonraEslesir() throws Exception {
        authService.unknown(LATE);
        long inv = invite("kullanici9@example.com");
        assertThat(jdbc.queryForObject("SELECT invitee_user_id FROM group_invitations WHERE id = ?", Long.class, inv))
                .isNull();

        authService.reset(); // kullanıcı 9 artık kayıtlı
        as(LATE, get("/api/invitations/me")).andExpect(jsonPath("$[0].id").value(inv));
        as(LATE, post(accept(inv))).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT invitee_user_id FROM group_invitations WHERE id = ?", Long.class, inv))
                .isEqualTo(LATE);
    }

    @Test
    void reddedilenDavetKabulEdilemez() throws Exception {
        long inv = invite("kullanici2@example.com");

        as(B, post("/api/invitations/" + inv + "/reject")).andExpect(status().isNoContent());
        assertThat(invitationStatus(inv)).isEqualTo("REJECTED");
        expectError(as(B, post(accept(inv))), 409, "INVITATION_NOT_PENDING");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM group_members WHERE user_id = ?", Integer.class, B)).isZero();
    }

    @Test
    void suresiDolmusDavet410() throws Exception {
        long inv = invite("kullanici2@example.com");
        expireInDb(inv);

        expectError(as(B, post(accept(inv))), 410, "INVITATION_EXPIRED");
    }

    // ---------- iptal ----------

    @Test
    void ownerBekleyenDavetiIptalEder() throws Exception {
        long inv = invite("kullanici2@example.com");

        as(A, delete(invitations() + "/" + inv)).andExpect(status().isNoContent());
        assertThat(invitationStatus(inv)).isEqualTo("CANCELLED");
        as(B, get("/api/invitations/me")).andExpect(jsonPath("$.length()").value(0));
        expectError(as(B, post(accept(inv))), 409, "INVITATION_NOT_PENDING");
        expectError(as(A, delete(invitations() + "/" + inv)), 409, "INVITATION_NOT_PENDING");

        long otherGroup = id(as(C, post("/api/groups"), "{\"name\":\"Diğer\"}"));
        expectError(as(C, delete("/api/groups/" + otherGroup + "/invitations/" + inv)), 404, "INVITATION_NOT_FOUND");
    }

    // ---------- kod ile katılma ----------

    @Test
    void kodlaKatilma_kucukHarfKabul_bekleyenDavetKapanir() throws Exception {
        long inv = invite("kullanici2@example.com");

        as(B, post("/api/groups/join"), "{\"inviteCode\":\" " + inviteCode().toLowerCase() + " \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myRole").value("MEMBER"));
        assertThat(invitationStatus(inv)).isEqualTo("ACCEPTED");
        assertThat(events.stream(GroupMemberJoinedEvent.class)).singleElement()
                .satisfies(e -> {
                    assertThat(e.via()).isEqualTo("INVITE_CODE");
                    assertThat(e.memberIds()).containsExactly(A);
                });

        expectError(as(B, post("/api/groups/join"), "{\"inviteCode\":\"" + inviteCode() + "\"}"),
                409, "GROUP_ALREADY_MEMBER");
        expectError(as(C, post("/api/groups/join"), "{\"inviteCode\":\"ZZZZZZZZ\"}"), 404, "INVITE_CODE_INVALID");
    }

    @Test
    void ayrilmisUyeAyniSatirlaGeriDoner() throws Exception {
        addMemberViaCode(B);
        long memberRowId = jdbc.queryForObject("SELECT id FROM group_members WHERE user_id = ?", Long.class, B);
        jdbc.update("UPDATE group_members SET status = 'LEFT' WHERE id = ?", memberRowId);

        addMemberViaCode(B);
        assertThat(jdbc.queryForMap("SELECT id, status, role FROM group_members WHERE user_id = ?", B))
                .containsEntry("id", memberRowId).containsEntry("status", "ACTIVE").containsEntry("role", "MEMBER");
    }

    @Test
    void arsivliGrubaKodlaKatilinamaz() throws Exception {
        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);

        expectError(as(B, post("/api/groups/join"), "{\"inviteCode\":\"" + inviteCode() + "\"}"), 409, "GROUP_ARCHIVED");
    }

    // ---------- job ----------

    @Test
    void expiryJobYalnizcaSuresiGecenBekleyenleriKapatir() throws Exception {
        long expired = invite("kullanici2@example.com");
        long active = invite("kullanici3@example.com");
        expireInDb(expired);

        assertThat(expiryJob.run()).isEqualTo(1);
        assertThat(invitationStatus(expired)).isEqualTo("EXPIRED");
        assertThat(invitationStatus(active)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT responded_at IS NOT NULL FROM group_invitations WHERE id = ?",
                Boolean.class, expired)).isTrue();
        // Kilit en az 1 dk tutulur (lockAtLeastFor): hemen ikinci çağrı metodu çalıştırmaz, null döner
        assertThat(expiryJob.run()).isNull();
        redis.delete("job-lock:group:" + InvitationExpiryJob.NAME);
        assertThat(expiryJob.run()).isZero(); // kilit kalkınca tekrar çalıştırmak güvenli
    }

    // ---------- yardımcılar ----------

    private String invitations() {
        return "/api/groups/" + groupId + "/invitations";
    }

    private static String accept(long invitationId) {
        return "/api/invitations/" + invitationId + "/accept";
    }

    private long invite(String email) throws Exception {
        return id(as(A, post(invitations()), "{\"email\":\"" + email + "\"}").andExpect(status().isCreated()));
    }

    private void addMemberViaCode(long userId) throws Exception {
        as(userId, post("/api/groups/join"), "{\"inviteCode\":\"" + inviteCode() + "\"}").andExpect(status().isOk());
    }

    /** CHECK(expires_at > created_at) bozulmasın diye ikisi birlikte geçmişe çekilir. */
    private void expireInDb(long invitationId) {
        Instant now = Instant.now();
        jdbc.update("UPDATE group_invitations SET created_at = ?, expires_at = ? WHERE id = ?",
                Timestamp.from(now.minus(Duration.ofDays(8))), Timestamp.from(now.minus(Duration.ofDays(1))),
                invitationId);
    }

    private String inviteCode() {
        return jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, groupId);
    }

    private String invitationStatus(long invitationId) {
        return jdbc.queryForObject("SELECT status FROM group_invitations WHERE id = ?", String.class, invitationId);
    }

    private long id(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String json) throws Exception {
        return as(userId, request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static void expectError(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
