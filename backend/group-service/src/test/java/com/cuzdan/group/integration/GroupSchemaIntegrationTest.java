package com.cuzdan.group.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupExpense;
import com.cuzdan.group.entity.GroupMember;
import com.cuzdan.group.entity.MemberRole;
import com.cuzdan.group.entity.SplitType;
import com.cuzdan.group.repository.ExpenseGroupRepository;
import com.cuzdan.group.repository.GroupExpenseRepository;
import com.cuzdan.group.repository.GroupMemberRepository;
import com.cuzdan.group.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * V1 şemasının son savunma hattı: uygulama katmanı atlansa bile bozuk veri yazılamamalı. Her kural için hem
 * reddedilen satır hem de hemen yanındaki geçerli durum denenir (kısıt fazla sıkı da olmamalı).
 */
class GroupSchemaIntegrationTest extends AbstractIntegrationTest {

    private static final String CODE = "ABCD2345";

    @Autowired
    private ExpenseGroupRepository groups;
    @Autowired
    private GroupMemberRepository members;
    @Autowired
    private GroupExpenseRepository expenses;
    @Autowired
    private TransactionTemplate tx;

    // ---------- entity eşlemesi ----------

    @Test
    void harcamaPaylariylaBirlikteKaydedilirOkunurVeSilinir() {
        ExpenseGroup group = groups.save(new ExpenseGroup("Ev", "Kira ve faturalar", 1L, CODE));
        members.save(new GroupMember(group, 1L, MemberRole.OWNER, "Ali Veli", "ali@example.com", Instant.now()));

        GroupExpense expense = new GroupExpense(group, 1L, new BigDecimal("100.00"), "Market",
                ExpenseCategory.FOOD, LocalDate.of(2026, 12, 6), SplitType.EQUAL, 1L);
        expense.addShare(3L, new BigDecimal("33.33"), null);
        expense.addShare(1L, new BigDecimal("33.34"), null);
        expense.addShare(2L, new BigDecimal("33.33"), null);
        Long id = expenses.save(expense).getId();

        // Paylar cascade ile yazıldı; okuma kullanıcıya göre sıralı (@OrderBy), toplam tutara eşit
        tx.executeWithoutResult(status -> {
            GroupExpense loaded = expenses.findById(id).orElseThrow();
            assertThat(loaded.getCurrency()).isEqualTo("TRY");
            assertThat(loaded.getShares()).extracting(s -> s.getUserId()).containsExactly(1L, 2L, 3L);
            assertThat(loaded.getShares().stream().map(s -> s.getShareAmount()).reduce(BigDecimal.ZERO, BigDecimal::add))
                    .isEqualByComparingTo(loaded.getAmount());
        });

        expenses.deleteById(id);
        assertThat(count("expense_shares")).isZero();
    }

    // ---------- üyeler ----------

    @Test
    void grupta_tekAktifOwner_ayrilanOwnerYerineYenisiAtanabilir() {
        long groupId = insertGroup(CODE);
        insertMember(groupId, 1L, "OWNER", "ACTIVE");
        insertMember(groupId, 2L, "MEMBER", "ACTIVE");
        insertMember(groupId, 3L, "MEMBER", "ACTIVE"); // birden fazla MEMBER serbest

        assertUniqueViolated("uk_group_members_active_owner", () -> insertMember(groupId, 4L, "OWNER", "ACTIVE"));

        // Devir sırası: önce eski OWNER MEMBER olur, sonra yenisi OWNER (aynı işlemde; kısıt her ifadede denetlenir)
        jdbc.update("UPDATE group_members SET role = 'MEMBER' WHERE group_id = ? AND user_id = 1", groupId);
        jdbc.update("UPDATE group_members SET role = 'OWNER' WHERE group_id = ? AND user_id = 2", groupId);
        assertThat(jdbc.queryForObject("SELECT user_id FROM group_members WHERE group_id = ? AND role = 'OWNER'",
                Long.class, groupId)).isEqualTo(2L);

        // Başka grubun OWNER'ı bu kısıta takılmaz
        insertMember(insertGroup("WXYZ6789"), 1L, "OWNER", "ACTIVE");
    }

    @Test
    void ayniKullaniciAyniGrubaIkinciKezEklenemez_gecersizRolVeDurumReddedilir() {
        long groupId = insertGroup(CODE);
        insertMember(groupId, 1L, "OWNER", "ACTIVE");
        assertUniqueViolated("uk_group_members_group_user", () -> insertMember(groupId, 1L, "MEMBER", "LEFT"));
        assertCheckViolated("ck_group_members_role", () -> insertMember(groupId, 2L, "ADMIN", "ACTIVE"));
        assertCheckViolated("ck_group_members_status", () -> insertMember(groupId, 2L, "MEMBER", "REMOVED"));
    }

    // ---------- davet kodu ----------

    @Test
    void davetKodu_sekizKarakter_buyukHarf_karisanKarakterYok_tekil() {
        insertGroup(CODE);
        assertUniqueViolated("uk_expense_groups_invite_code", () -> insertGroup(CODE));
        assertCheckViolated("ck_expense_groups_invite_code", () -> insertGroup("abcd2345")); // küçük harf
        assertCheckViolated("ck_expense_groups_invite_code", () -> insertGroup("ABCD0345")); // 0 (O ile karışır)
        assertCheckViolated("ck_expense_groups_invite_code", () -> insertGroup("ABCDI345")); // I (1 ile karışır)
        assertCheckViolated("ck_expense_groups_invite_code", () -> insertGroup("ABC2345"));  // 7 karakter
        assertCheckViolated("ck_expense_groups_status", () -> jdbc.update("""
                INSERT INTO expense_groups (name, owner_id, invite_code, status, created_at, updated_at)
                VALUES ('X', 1, 'QRST2345', 'DELETED', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))"""));
    }

    // ---------- davetler ----------

    @Test
    void ayniGrubaAyniEpostayaTekBekleyenDavet_yanitlanincaYenisiGonderilebilir() {
        long groupId = insertGroup(CODE);
        insertInvitation(groupId, "ayse@example.com", "PENDING", false);
        assertUniqueViolated("uk_group_invitations_pending",
                () -> insertInvitation(groupId, "ayse@example.com", "PENDING", false));
        // Collation büyük/küçük harf duyarsız: "Ayse" ile "ayse" aynı e-posta sayılır
        assertUniqueViolated("uk_group_invitations_pending",
                () -> insertInvitation(groupId, "Ayse@Example.com", "PENDING", false));

        // Başka grup serbest; ilk davet reddedilince aynı adrese yeni davet serbest
        insertInvitation(insertGroup("WXYZ6789"), "ayse@example.com", "PENDING", false);
        jdbc.update("UPDATE group_invitations SET status = 'REJECTED', responded_at = UTC_TIMESTAMP(6) WHERE group_id = ?",
                groupId);
        insertInvitation(groupId, "ayse@example.com", "PENDING", false);
    }

    @Test
    void turkceCollationTuzagi_buyukIileKucukIAyniHarfSayilmaz() {
        // utf8mb4_turkish_ci'de I'nın küçüğü ı, İ'nin küçüğü i: "ALI" ile "ali" FARKLI. E-posta adresleri servis
        // katmanında Locale.ROOT ile küçük harfe çevrilmeli (5.5); yoksa aynı kişiye iki bekleyen davet gidebilir.
        long groupId = insertGroup(CODE);
        insertInvitation(groupId, "ali@example.com", "PENDING", false);
        insertInvitation(groupId, "ALI@example.com", "PENDING", false);
        assertThat(count("group_invitations")).isEqualTo(2);
    }

    @Test
    void davetDurumuYanitAniylaTutarli_sureOlusturmadanSonra() {
        long groupId = insertGroup(CODE);
        assertCheckViolated("ck_group_invitations_responded", () -> insertInvitation(groupId, "a@x.com", "PENDING", true));
        assertCheckViolated("ck_group_invitations_responded", () -> insertInvitation(groupId, "b@x.com", "ACCEPTED", false));
        insertInvitation(groupId, "c@x.com", "CANCELLED", true);
        assertCheckViolated("ck_group_invitations_expiry", () -> jdbc.update("""
                INSERT INTO group_invitations (group_id, inviter_id, invitee_email, expires_at, created_at, updated_at)
                VALUES (?, 1, 'd@x.com', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", groupId));
    }

    // ---------- harcamalar ve paylar ----------

    @Test
    void harcamaVePayKisitlari() {
        long groupId = insertGroup(CODE);
        assertCheckViolated("ck_group_expenses_amount", () -> insertExpense(groupId, "0.00", "FOOD", "EQUAL"));
        assertCheckViolated("ck_group_expenses_category", () -> insertExpense(groupId, "10.00", "CAR", "EQUAL"));
        assertCheckViolated("ck_group_expenses_split_type", () -> insertExpense(groupId, "10.00", "FOOD", "RATIO"));

        long expenseId = insertExpense(groupId, "0.02", "FOOD", "EQUAL");
        insertShare(expenseId, 1L, "0.01", null);
        insertShare(expenseId, 2L, "0.01", null);
        insertShare(expenseId, 3L, "0.00", null); // kuruş yuvarlamasında 0 pay mümkün
        assertUniqueViolated("uk_expense_shares_expense_user", () -> insertShare(expenseId, 1L, "0.00", null));
        assertCheckViolated("ck_expense_shares_amount", () -> insertShare(expenseId, 4L, "-0.01", null));
        assertCheckViolated("ck_expense_shares_percent", () -> insertShare(expenseId, 4L, "1.00", "100.01"));
        insertShare(expenseId, 5L, "0.00", "100.00");
    }

    // ---------- borç kapatma ----------

    @Test
    void odemeKisitlari() {
        long groupId = insertGroup(CODE);
        insertSettlement(groupId, 1L, 2L, "50.00", "PENDING", false);
        assertCheckViolated("ck_settlements_parties", () -> insertSettlement(groupId, 1L, 1L, "50.00", "PENDING", false));
        assertCheckViolated("ck_settlements_amount", () -> insertSettlement(groupId, 1L, 2L, "0.00", "PENDING", false));
        assertCheckViolated("ck_settlements_confirmed_at", () -> insertSettlement(groupId, 1L, 2L, "50.00", "CONFIRMED", false));
        assertCheckViolated("ck_settlements_confirmed_at", () -> insertSettlement(groupId, 1L, 2L, "50.00", "REJECTED", true));
        insertSettlement(groupId, 1L, 2L, "50.00", "CONFIRMED", true);
        insertSettlement(groupId, 1L, 2L, "50.00", "REJECTED", false);
    }

    // ---------- yardımcılar (doğrudan SQL: uygulama katmanının kurallarını atlayıp şemayı sınamak için) ----------

    private long insertGroup(String code) {
        jdbc.update("""
                INSERT INTO expense_groups (name, owner_id, invite_code, created_at, updated_at)
                VALUES ('Grup', 1, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", code);
        return lastId();
    }

    private void insertMember(long groupId, long userId, String role, String status) {
        jdbc.update("""
                INSERT INTO group_members (group_id, user_id, role, display_name, email, status, joined_at, created_at, updated_at)
                VALUES (?, ?, ?, 'Ad', 'e@x.com', ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                groupId, userId, role, status);
    }

    private void insertInvitation(long groupId, String email, String status, boolean responded) {
        jdbc.update("""
                INSERT INTO group_invitations (group_id, inviter_id, invitee_email, status, expires_at, responded_at,
                                               created_at, updated_at)
                VALUES (?, 1, ?, ?, UTC_TIMESTAMP(6) + INTERVAL 7 DAY, IF(?, UTC_TIMESTAMP(6), NULL),
                        UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", groupId, email, status, responded);
    }

    private long insertExpense(long groupId, String amount, String category, String splitType) {
        jdbc.update("""
                INSERT INTO group_expenses (group_id, paid_by_user_id, amount, description, category, expense_date,
                                            split_type, created_by, created_at, updated_at)
                VALUES (?, 1, ?, 'Harcama', ?, '2026-12-06', ?, 1, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                groupId, new BigDecimal(amount), category, splitType);
        return lastId();
    }

    private void insertShare(long expenseId, long userId, String amount, String percent) {
        jdbc.update("""
                INSERT INTO expense_shares (group_expense_id, user_id, share_amount, share_percent, created_at, updated_at)
                VALUES (?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                expenseId, userId, new BigDecimal(amount), percent == null ? null : new BigDecimal(percent));
    }

    private void insertSettlement(long groupId, long from, long to, String amount, String status, boolean confirmed) {
        jdbc.update("""
                INSERT INTO settlements (group_id, from_user_id, to_user_id, amount, status, confirmed_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, IF(?, UTC_TIMESTAMP(6), NULL), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                groupId, from, to, new BigDecimal(amount), status, confirmed);
    }

    private long lastId() {
        return jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }
}
