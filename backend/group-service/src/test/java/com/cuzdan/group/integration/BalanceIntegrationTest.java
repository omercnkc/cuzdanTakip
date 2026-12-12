package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.group.service.BalanceQuery;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/** Bakiyeler, sadeleştirme ve bakiye önbelleği (5.9). A (1) sahip; B (2), C (3), D (4) üyeler; E (5) dışarıdan. */
class BalanceIntegrationTest extends AbstractIntegrationTest {

    private static final long A = 1L;
    private static final long B = 2L;
    private static final long C = 3L;
    private static final long D = 4L;
    private static final long E = 5L;

    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private BalanceQuery balanceQuery;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private long groupId;

    @BeforeEach
    void setUp() throws Exception {
        String body = as(A, post("/api/groups"), "{\"name\":\"Tatil\"}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        groupId = objectMapper.readTree(body).get("id").asLong();
        String code = jdbc.queryForObject("SELECT invite_code FROM expense_groups WHERE id = ?", String.class, groupId);
        for (long user : new long[] {B, C, D}) {
            as(user, post("/api/groups/join"), "{\"inviteCode\":\"" + code + "\"}").andExpect(status().isOk());
        }
    }

    @Test
    void bakiyelerVeSadelestirme() throws Exception {
        // A 400 öder, dörde eşit (100'er): A +300, B/C/D −100
        expense(A, "400.00", List.of(A, B, C, D));
        // B 90 öder, B ve C'ye eşit (45'er): B +45, C −45
        expense(B, "90.00", List.of(B, C));
        // Net: A +300, B −55, C −145, D −100 (toplam 0)

        as(D, get(balances()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].userId", contains(1, 2, 4, 3)))
                .andExpect(jsonPath("$[*].balance", contains(300.0, -55.0, -100.0, -145.0)))
                .andExpect(jsonPath("$[0].displayName").value("Ad1 Soyad1"))
                .andExpect(jsonPath("$[0].active").value(true));
        // En büyük borçlu (C 145) en büyük alacaklıya (A) önce öder; 3 borçlu → 3 ödeme
        as(B, get(balances() + "/simplified"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].fromUserId", contains(3, 4, 2)))
                .andExpect(jsonPath("$[*].toUserId", contains(1, 1, 1)))
                .andExpect(jsonPath("$[*].amount", contains(145.0, 100.0, 55.0)))
                .andExpect(jsonPath("$[0].fromName").value("Ad3 Soyad3"))
                .andExpect(jsonPath("$[0].toName").value("Ad1 Soyad1"));
    }

    @Test
    void harcamaYokkenHerkes0_sadelestirmeBos_yetki() throws Exception {
        as(A, get(balances())).andExpect(jsonPath("$[*].balance", contains(0.0, 0.0, 0.0, 0.0)));
        as(A, get(balances() + "/simplified")).andExpect(jsonPath("$.length()").value(0));
        expectError(as(E, get(balances())), 403, "GROUP_NOT_MEMBER");
        expectError(as(E, get(balances() + "/simplified")), 403, "GROUP_NOT_MEMBER");
        jdbc.update("UPDATE expense_groups SET status = 'ARCHIVED' WHERE id = ?", groupId);
        as(A, get(balances())).andExpect(status().isOk()); // arşivli grup okunur
    }

    @Test
    void ikinciOkumaOnbellektenGelir_harcamaCommitSonrasiSiler() throws Exception {
        expense(A, "100.00", List.of(A, B));
        as(A, get(balances())).andExpect(jsonPath("$[0].balance").value(50.0));

        String key = "group:balances:" + groupId;
        assertThat(redis.hasKey(key)).isTrue();
        assertThat(redis.getExpire(key)).isBetween(Duration.ofMinutes(29).toSeconds(), Duration.ofMinutes(30).toSeconds());
        assertThat(redis.opsForValue().get(key)).contains("BalanceSnapshot");

        // DB'yi önbelleği atlayarak değiştir: yanıt değişmiyorsa veri önbellekten geliyordur
        jdbc.update("UPDATE group_expenses SET amount = 300.00 WHERE group_id = ?", groupId);
        as(A, get(balances())).andExpect(jsonPath("$[0].balance").value(50.0));

        // API üzerinden yazma önbelleği siler: sonraki okuma DB'den (önceki elle değişiklik de görünür)
        expense(B, "10.00", List.of(A, B)); // A −5, B +5
        assertThat(redis.hasKey(key)).isFalse();
        as(A, get(balances())).andExpect(jsonPath("$[*].balance", contains(245.0, 0.0, 0.0, -45.0)));
    }

    @Test
    void silmeVeDuzenlemeDeOnbellegiSiler() throws Exception {
        long id = expense(A, "100.00", List.of(A, B));
        String key = "group:balances:" + groupId;

        as(A, get(balances()));
        as(A, mvcPut(id), body(A, "60.00", List.of(A, B))).andExpect(status().isOk());
        assertThat(redis.hasKey(key)).isFalse();
        as(A, get(balances())).andExpect(jsonPath("$[0].balance").value(30.0));

        as(A, delete(expenses() + "/" + id)).andExpect(status().isNoContent());
        assertThat(redis.hasKey(key)).isFalse();
        as(A, get(balances())).andExpect(jsonPath("$[0].balance").value(0.0));
    }

    /**
     * transactionAware önbellek: evict işlem içindeyken uygulanmaz, commit'te uygulanır; geri alınan işlemde hiç
     * uygulanmaz. Önce silinseydi, commit'ten önce gelen bir okuma eski bakiyeyi yeniden önbelleğe yazabilirdi.
     */
    @Test
    void evictCommitSonrasiUygulanir_rollbackteUygulanmaz() throws Exception {
        String key = "group:balances:" + groupId;
        as(A, get(balances()));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        tx.executeWithoutResult(status -> {
            balanceQuery.evict(groupId);
            status.setRollbackOnly();
        });
        assertThat(redis.hasKey(key)).as("rollback: önbellek kalmalı").isTrue();

        tx.executeWithoutResult(status -> {
            balanceQuery.evict(groupId);
            assertThat(redis.hasKey(key)).as("commit öncesi: henüz silinmemeli").isTrue();
        });
        assertThat(redis.hasKey(key)).as("commit sonrası: silinmeli").isFalse();
    }

    /** Kurallar önbelleğe güvenmez: önbellek eski "0" gösterse de ayrılma DB'deki borcu görür. */
    @Test
    void ayrilmaKuraliOnbellegiDegilDbyiOkur() throws Exception {
        as(B, get(balances())).andExpect(jsonPath("$[*].balance", contains(0.0, 0.0, 0.0, 0.0))); // önbelleğe 0 yazıldı
        // Önbelleği atlayarak B'ye borç yaz (A 20 ödedi, B'nin payı 20)
        jdbc.update("""
                INSERT INTO group_expenses (group_id, paid_by_user_id, amount, currency, description, category,
                    expense_date, split_type, created_by, created_at, updated_at)
                VALUES (?, 1, 20.00, 'TRY', 'Elle', 'OTHER', '2026-12-01', 'EXACT', 1, NOW(6), NOW(6))""", groupId);
        Long expenseId = jdbc.queryForObject("SELECT id FROM group_expenses WHERE group_id = ?", Long.class, groupId);
        jdbc.update("INSERT INTO expense_shares (group_expense_id, user_id, share_amount, created_at, updated_at) "
                + "VALUES (?, 2, 20.00, NOW(6), NOW(6))", expenseId);
        as(B, get(balances())).andExpect(jsonPath("$[*].balance", contains(0.0, 0.0, 0.0, 0.0))); // hâlâ önbellek

        expectError(as(B, post("/api/groups/" + groupId + "/leave")), 422, "GROUP_BALANCE_NOT_ZERO");
        expectError(as(A, delete("/api/groups/" + groupId)), 422, "GROUP_BALANCE_NOT_ZERO");
    }

    // ---------- yardımcılar ----------

    private String balances() {
        return "/api/groups/" + groupId + "/balances";
    }

    private String expenses() {
        return "/api/groups/" + groupId + "/expenses";
    }

    private MockHttpServletRequestBuilder mvcPut(long id) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put(expenses() + "/" + id);
    }

    private long expense(long paidBy, String amount, List<Long> participants) throws Exception {
        String response = as(paidBy, post(expenses()), body(paidBy, amount, participants))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    private static String body(long paidBy, String amount, List<Long> participants) {
        return """
                {"description":"Harcama","amount":%s,"paidByUserId":%d,"expenseDate":"2026-12-05",
                 "splitType":"EQUAL","participantIds":%s}""".formatted(amount, paidBy, participants);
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
