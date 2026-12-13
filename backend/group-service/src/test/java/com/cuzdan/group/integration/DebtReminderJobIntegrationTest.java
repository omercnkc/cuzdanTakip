package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.event.DebtReminderEvent;
import com.cuzdan.group.event.DebtReminderEvent.GroupDebt;
import com.cuzdan.group.job.DebtReminderJob;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

/**
 * Borç hatırlatma job'u (5.12). A (1), B (2), C (3), D (4).
 * <pre>
 * "Ev"    (A sahip; A, B, C): A 300 öder, üçe eşit → A +200, B −100, C −100
 * "Tatil" (A sahip; A, B)   : B 100 öder, ikiye eşit → B +50,  A −50
 * "Kira"  (D sahip; D, C)   : D 80 öder, ikiye eşit  → D +40,  C −40
 * "Sakin" (D sahip; D, A)   : harcama yok
 * </pre>
 * Beklenen: A [Tatil 50], B [Ev 100] (Tatil'deki alacağı Ev'deki borcundan düşülmez), C [Ev 100, Kira 40], D yok.
 */
@RecordApplicationEvents
class DebtReminderJobIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private DebtReminderJob job;
    @Autowired
    private ApplicationEvents events;

    private long home;
    private long trip;
    private long rent;

    @BeforeEach
    void setUp() throws Exception {
        home = group(A, "Ev", B, C);
        trip = group(A, "Tatil", B);
        rent = group(D, "Kira", C);
        group(D, "Sakin", A);
        expense(home, A, "300.00", List.of(A, B, C));
        expense(trip, B, "100.00", List.of(A, B));
        expense(rent, D, "80.00", List.of(C, D));
    }

    @AfterEach
    void resetBatchSize() {
        // ReflectionTestUtils Spring proxy'sinin arkasındaki asıl nesneye yazar; bean tüm testlerde ortak
        ReflectionTestUtils.setField(job, "batchSize", 500);
    }

    @Test
    void borclularaKullaniciBasinaTekOlay_alacakliVeOdesmisAtlanir() {
        assertThat(job.run()).isEqualTo(3);

        assertThat(reminders()).containsExactly(
                new DebtReminderEvent(A, List.of(debt(trip, "Tatil", "50.00"))),
                new DebtReminderEvent(B, List.of(debt(home, "Ev", "100.00"))),
                // birden çok grup tek olayda, büyük borç önce
                new DebtReminderEvent(C, List.of(debt(home, "Ev", "100.00"), debt(rent, "Kira", "40.00"))));
    }

    @Test
    void parcaSinirlari_sonucuDegistirmez() {
        job.run();
        List<DebtReminderEvent> expected = reminders();

        // 4 grup: 1'lik parçalar (4 dolu + 1 boş sorgu), 2'lik (2 dolu + 1 boş), 3'lük (dolu + yarım)
        for (int size : new int[] {1, 2, 3}) {
            ReflectionTestUtils.setField(job, "batchSize", size);
            redis.delete("job-lock:group:" + DebtReminderJob.NAME);
            events.clear();
            assertThat(job.run()).as("batchSize=%d", size).isEqualTo(3);
            assertThat(reminders()).as("batchSize=%d", size).isEqualTo(expected);
        }
    }

    @Test
    void onayBekleyenOdeme_kalanBorcuHatirlatir_tamamiOdendiyseAtlar() throws Exception {
        as(B, post(settlements(home)), pay(A, "60.00")).andExpect(status().isCreated());   // 100 − 60 = 40 kalır
        as(C, post(settlements(home)), pay(A, "100.00")).andExpect(status().isCreated());  // Ev borcu bitti

        assertThat(job.run()).isEqualTo(3);

        assertThat(reminders()).containsExactly(
                new DebtReminderEvent(A, List.of(debt(trip, "Tatil", "50.00"))),
                new DebtReminderEvent(B, List.of(debt(home, "Ev", "40.00"))),
                new DebtReminderEvent(C, List.of(debt(rent, "Kira", "40.00"))));
    }

    @Test
    void onaylananOdeme_bakiyeyeGirer_reddedilenHicSayilmaz() throws Exception {
        long confirmed = settlement(B, home, A, "100.00");
        as(A, post(settlements(home) + "/" + confirmed + "/confirm")).andExpect(status().isOk());
        long rejected = settlement(C, home, A, "100.00");
        as(A, post(settlements(home) + "/" + rejected + "/reject")).andExpect(status().isOk());

        job.run();

        assertThat(reminders()).extracting(DebtReminderEvent::userId).containsExactly(A, C);
        assertThat(reminders().get(1).groups()).first().isEqualTo(debt(home, "Ev", "100.00"));
    }

    @Test
    void arsivliGrupVeAktifOlmayanUye_atlanir() {
        // Kurallar gereği arşivli grupta ve ayrılan üyede bakiye 0'dır; filtreler veri yine de tutarsızsa korur
        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", trip);
        jdbc.update("UPDATE group_members SET status = 'LEFT' WHERE group_id = ? AND user_id = ?", home, C);
        jdbc.update("UPDATE group_members SET status = 'USER_PASSIVE' WHERE group_id = ? AND user_id = ?", home, B);

        assertThat(job.run()).isEqualTo(1);

        assertThat(reminders()).containsExactly(new DebtReminderEvent(C, List.of(debt(rent, "Kira", "40.00"))));
    }

    @Test
    void silinenHarcama_borcOlusturmaz() throws Exception {
        long id = jdbc.queryForObject("SELECT id FROM group_expenses WHERE group_id = ?", Long.class, rent);
        as(D, delete("/api/groups/" + rent + "/expenses/" + id)).andExpect(status().isNoContent());

        job.run();

        assertThat(reminders()).filteredOn(e -> e.userId() == C).singleElement()
                .extracting(DebtReminderEvent::groups).isEqualTo(List.of(debt(home, "Ev", "100.00")));
    }

    @Test
    void kilit_ikinciCagriCalismaz() {
        assertThat(job.run()).isEqualTo(3);
        // Kilit en az 1 dk tutulur (lockAtLeastFor): servisin ikinci kopyası aynı haftada tekrar göndermez
        assertThat(job.run()).isNull();
        assertThat(reminders()).hasSize(3);
    }

    // ---------- yardımcılar ----------

    private List<DebtReminderEvent> reminders() {
        return events.stream(DebtReminderEvent.class).toList();
    }

    private static GroupDebt debt(long groupId, String name, String amount) {
        return new GroupDebt(groupId, name, new BigDecimal(amount), "TRY");
    }

    private static String settlements(long groupId) {
        return "/api/groups/" + groupId + "/settlements";
    }

    private static String pay(long to, String amount) {
        return "{\"toUserId\":%d,\"amount\":%s}".formatted(to, amount);
    }

    private long settlement(long from, long groupId, long to, String amount) throws Exception {
        String body = as(from, post(settlements(groupId)), pay(to, amount)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private long group(long owner, String name, long... members) throws Exception {
        String body = as(owner, post("/api/groups"), "{\"name\":\"" + name + "\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(body).get("id").asLong();
        String code = jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, id);
        for (long member : members) {
            as(member, post("/api/groups/join"), "{\"inviteCode\":\"" + code + "\"}").andExpect(status().isOk());
        }
        return id;
    }

    private void expense(long groupId, long paidBy, String amount, List<Long> participants) throws Exception {
        as(paidBy, post("/api/groups/" + groupId + "/expenses"), """
                {"description":"Harcama","amount":%s,"paidByUserId":%d,"category":"OTHER","expenseDate":"%s",
                 "splitType":"EQUAL","participantIds":%s}""".formatted(amount, paidBy, LocalDate.now(), participants))
                .andExpect(status().isCreated());
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request) throws Exception {
        return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer(userId)));
    }

    private ResultActions as(long userId, MockHttpServletRequestBuilder request, String json) throws Exception {
        return as(userId, request.contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
