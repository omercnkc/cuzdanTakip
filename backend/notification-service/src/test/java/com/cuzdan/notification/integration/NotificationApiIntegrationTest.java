package com.cuzdan.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.notification.support.AbstractIntegrationTest;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

/**
 * 6.8 bildirim API'si: gerçek MySQL ve Redis, MockMvc ile imzalı JWT. Bildirimler doğrudan tabloya yazılır
 * (üretimleri 6.6/6.7 testlerinde sınandı); kullanıcı 1'in yanında 2'nin kayıtları da var, hiçbiri 1'e görünmemeli.
 */
class NotificationApiIntegrationTest extends AbstractIntegrationTest {

    private static final long ME = 1L;
    private static final long OTHER = 2L;
    private static final String KEY = "notif:unread:" + ME;

    @Test
    void listeYalnizcaKendiBildirimleriniEnYeniOnceDoner_filtrelerVeSayfalama() throws Exception {
        long oldest = insert(ME, "BILL", false, "2026-12-01 09:00:00");
        long read = insert(ME, "GROUP_EXPENSE", true, "2026-12-02 09:00:00");
        long newest = insert(ME, "BILL", false, "2026-12-03 09:00:00");
        insert(OTHER, "BILL", false, "2026-12-04 09:00:00");

        mvc.perform(get("/api/notifications").header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) newest, (int) read, (int) oldest)))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].isRead").value(false))
                .andExpect(jsonPath("$.content[0].readAt").value(nullValue()))
                .andExpect(jsonPath("$.content[1].isRead").value(true))
                .andExpect(jsonPath("$.content[0].refType").value("BILL"))
                .andExpect(jsonPath("$.content[0].refId").value(4));

        mvc.perform(get("/api/notifications?isRead=false&type=BILL&size=1&sort=title,asc")
                        .header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id").value(contains((int) newest))) // sort yok sayıldı
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2));

        mvc.perform(get("/api/notifications?type=YOK").header("Authorization", bearer(ME)))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
    }

    @Test
    void okunmamisSayisiRedisteCachelenir_okunduVeTumunuOkunduCacheiSiler() throws Exception {
        long first = insert(ME, "BILL", false, "2026-12-01 09:00:00");
        insert(ME, "BILL", false, "2026-12-02 09:00:00");
        insert(ME, "BILL", true, "2026-12-03 09:00:00");
        insert(OTHER, "BILL", false, "2026-12-03 09:00:00");

        unreadCount(2);
        assertThat(redis.opsForValue().get(KEY)).isEqualTo("2");
        assertThat(redis.getExpire(KEY)).isBetween(1L, 300L);

        // İkinci istek veritabanına inmez: cache'teki değer döner
        redis.opsForValue().set(KEY, "7");
        unreadCount(7);

        mvc.perform(patch("/api/notifications/{id}/read", first).header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true))
                .andExpect(jsonPath("$.readAt").value(notNullValue()));
        assertThat(redis.hasKey(KEY)).isFalse();
        unreadCount(1);

        mvc.perform(patch("/api/notifications/read-all").header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));
        assertThat(redis.hasKey(KEY)).isFalse();
        unreadCount(0);
        mvc.perform(patch("/api/notifications/read-all").header("Authorization", bearer(ME)))
                .andExpect(jsonPath("$.updated").value(0));
        // Diğer kullanıcınınkine dokunulmadı
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = FALSE",
                Long.class, OTHER)).isEqualTo(1);
    }

    @Test
    void okunduIsaretlemeIdempotenttir_baskasininBildirimi404() throws Exception {
        long mine = insert(ME, "SYSTEM", false, "2026-12-01 09:00:00");
        long others = insert(OTHER, "SYSTEM", false, "2026-12-01 09:00:00");

        mvc.perform(patch("/api/notifications/{id}/read", mine).header("Authorization", bearer(ME)))
                .andExpect(status().isOk());
        Object readAt = jdbc.queryForObject("SELECT read_at FROM notifications WHERE id = ?", Object.class, mine);
        mvc.perform(patch("/api/notifications/{id}/read", mine).header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isRead").value(true));
        assertThat(jdbc.queryForObject("SELECT read_at FROM notifications WHERE id = ?", Object.class, mine))
                .isEqualTo(readAt);

        mvc.perform(patch("/api/notifications/{id}/read", others).header("Authorization", bearer(ME)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
        assertThat(jdbc.queryForObject("SELECT is_read FROM notifications WHERE id = ?", Boolean.class, others))
                .isFalse();
    }

    @Test
    void silme_kendiBildirimi204_baskasininki404() throws Exception {
        long mine = insert(ME, "SYSTEM", false, "2026-12-01 09:00:00");
        long others = insert(OTHER, "SYSTEM", false, "2026-12-01 09:00:00");
        redis.opsForValue().set(KEY, "1");

        mvc.perform(delete("/api/notifications/{id}", mine).header("Authorization", bearer(ME)))
                .andExpect(status().isNoContent());
        assertThat(redis.hasKey(KEY)).isFalse(); // okunmamış silindi, sayı değişti
        mvc.perform(delete("/api/notifications/{id}", mine).header("Authorization", bearer(ME)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/notifications/{id}", others).header("Authorization", bearer(ME)))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notifications", Long.class)).isEqualTo(1);
    }

    @Test
    void tercihler_satirYoksaVarsayilan_putIlkKezAcar_eksikAlan400_kapatilanTurUretilmez() throws Exception {
        mvc.perform(get("/api/notifications/preferences").header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailEnabled").value(true))
                .andExpect(jsonPath("$.groupUpdates").value(true))
                .andExpect(jsonPath("$.debtReminders").value(true));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM notification_preferences", Long.class)).isZero();

        String body = """
                {"emailEnabled":false,"budgetAlerts":true,"subscriptionReminders":true,
                 "billReminders":false,"groupUpdates":true,"debtReminders":true}""";
        mvc.perform(put("/api/notifications/preferences").header("Authorization", bearer(ME))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailEnabled").value(false))
                .andExpect(jsonPath("$.billReminders").value(false));
        mvc.perform(get("/api/notifications/preferences").header("Authorization", bearer(ME)))
                .andExpect(jsonPath("$.billReminders").value(false))
                .andExpect(jsonPath("$.budgetAlerts").value(true));

        mvc.perform(put("/api/notifications/preferences").header("Authorization", bearer(ME))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"emailEnabled\":true}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.length()").value(5));

        // Tercih tüketiciye de yansır: fatura bildirimi üretilmez, aylık özet (kapatılamaz) üretilir
        send("bill.due.reminder", Map.of("userId", ME, "billId", 4, "name", "Elektrik", "amount", "450",
                "dueDate", "2026-12-14", "daysLeft", 1));
        send("monthly.summary.ready", Map.of("userId", ME, "period", "2026-11", "totalIncome", "0",
                "totalExpense", "0", "net", "0", "transactionCount", 0));
        await(() -> count(ME) == 1);
        assertThat(jdbc.queryForObject("SELECT type FROM notifications WHERE user_id = ?", String.class, ME))
                .isEqualTo("MONTHLY_SUMMARY");
    }

    @Test
    void yeniBildirimGelinceOkunmamisSayisiCacheiSilinir() throws Exception {
        unreadCount(0);
        assertThat(redis.opsForValue().get(KEY)).isEqualTo("0");

        send("monthly.summary.ready", Map.of("userId", ME, "period", "2026-11", "totalIncome", "0",
                "totalExpense", "0", "net", "0", "transactionCount", 0));
        await(() -> !Boolean.TRUE.equals(redis.hasKey(KEY)));
        unreadCount(1);
    }

    // ---------- yardımcılar ----------

    private void unreadCount(long expected) throws Exception {
        mvc.perform(get("/api/notifications/unread-count").header("Authorization", bearer(ME)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(expected));
    }

    /** ref: BILL türünde BILL/4, diğerlerinde yok. */
    private long insert(long userId, String type, boolean read, String createdAt) {
        boolean bill = "BILL".equals(type);
        // Üretilen id KeyHolder ile aynı bağlantıdan alınır (LAST_INSERT_ID havuzdaki başka bağlantıya düşebilir)
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("INSERT INTO notifications (user_id, type, title, message, "
                    + "ref_type, ref_id, is_read, read_at, created_at) VALUES (?, ?, 'Başlık', 'Metin', ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, userId);
            ps.setString(2, type);
            ps.setString(3, bill ? "BILL" : null);
            ps.setObject(4, bill ? 4L : null);
            ps.setBoolean(5, read);
            ps.setString(6, read ? createdAt : null);
            ps.setString(7, createdAt);
            return ps;
        }, key);
        return key.getKey().longValue();
    }

    private long count(long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM notifications WHERE user_id = ?", Long.class, userId);
    }
}
