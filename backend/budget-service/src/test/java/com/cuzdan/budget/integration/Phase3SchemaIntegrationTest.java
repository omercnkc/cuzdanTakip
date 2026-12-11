package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.entity.Bill;
import com.cuzdan.budget.entity.BillRecurrence;
import com.cuzdan.budget.entity.BillStatus;
import com.cuzdan.budget.entity.BillingCycle;
import com.cuzdan.budget.entity.Budget;
import com.cuzdan.budget.entity.Subscription;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.repository.BillRepository;
import com.cuzdan.budget.repository.BudgetRepository;
import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.SubscriptionRepository;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Faz 3.1: V3 migration'ının kısıtları, yeni entity eşlemeleri ve dört tabloya genişleyen kategori kullanım kontrolü.
 * Uygulama kodu henüz bu tablolara yazmadığı için kayıtlar doğrudan SQL ile eklenir (son savunma hattı testi).
 */
class Phase3SchemaIntegrationTest extends AbstractIntegrationTest {

    private static final long USER = 5001L;
    private static final long OTHER_USER = 5002L;

    @Autowired
    private SubscriptionRepository subscriptionRepository;
    @Autowired
    private BillRepository billRepository;
    @Autowired
    private BudgetRepository budgetRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    // ---------- budgets ----------

    @Test
    void ayniAyaIkinciToplamButceEklenemez() {
        insertBudget(USER, null, "2026-12-01", "5000.00");
        // category_key (COALESCE(category_id, 0)) olmasa NULL'lar UK'de çakışmaz, bu satır eklenirdi
        assertThatThrownBy(() -> insertBudget(USER, null, "2026-12-01", "6000.00"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_budgets_user_category_period");

        insertBudget(USER, null, "2027-01-01", "5000.00");       // başka ay
        insertBudget(OTHER_USER, null, "2026-12-01", "5000.00"); // başka kullanıcı
        insertBudget(USER, GROCERY, "2026-12-01", "1500.00");    // aynı ayda kategori bütçesi toplamla yan yana
        assertThatThrownBy(() -> insertBudget(USER, GROCERY, "2026-12-01", "2000.00"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void butceKisitlari() {
        assertCheckViolated("ck_budgets_period_first_day", () -> insertBudget(USER, null, "2026-12-15", "100.00"));
        assertCheckViolated("ck_budgets_limit", () -> insertBudget(USER, null, "2026-12-01", "0.00"));
        assertCheckViolated("ck_budgets_threshold", () -> jdbc.update("""
                INSERT INTO budgets (user_id, period, limit_amount, alert_threshold, created_at, updated_at)
                VALUES (?, '2026-12-01', 100, 0, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER));
        assertCheckViolated("ck_budgets_alert_level", () -> jdbc.update("""
                INSERT INTO budgets (user_id, period, limit_amount, last_alert_level, created_at, updated_at)
                VALUES (?, '2026-12-01', 100, 101, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER));
    }

    // ---------- bills ----------

    @Test
    void faturaOdemeTutarliligi() {
        long tx = insertTransaction(USER, BILL, "BILL", 1L, "2026-12-05");
        // ödendi ama gider kaydı yok
        assertCheckViolated("ck_bills_paid_consistency", () -> insertBill("PAID", "2026-12-05", null));
        // bekliyor ama ödeme tarihi / gider kaydı var
        assertCheckViolated("ck_bills_paid_consistency", () -> insertBill("PENDING", "2026-12-05", null));
        assertCheckViolated("ck_bills_paid_consistency", () -> insertBill("OVERDUE", null, tx));
        assertCheckViolated("ck_bills_status", () -> insertBill("CANCELLED", null, null));

        insertBill("PENDING", null, null);
        insertBill("PAID", "2026-12-05", tx);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM bills", Integer.class)).isEqualTo(2);
    }

    // ---------- subscriptions ----------

    @Test
    void abonelikKisitlari() {
        assertCheckViolated("ck_subscriptions_amount", () -> insertSubscription("0.00", "MONTHLY", "2026-12-01", 3, null));
        assertCheckViolated("ck_subscriptions_cycle", () -> insertSubscription("10.00", "DAILY", "2026-12-01", 3, null));
        assertCheckViolated("ck_subscriptions_reminder", () -> insertSubscription("10.00", "MONTHLY", "2026-12-01", 31, null));
        // sonraki ödeme başlangıçtan önce olamaz
        assertCheckViolated("ck_subscriptions_next_after_start",
                () -> insertSubscription("10.00", "MONTHLY", "2026-11-30", 3, null));
        assertCheckViolated("ck_subscriptions_end_after_start",
                () -> insertSubscription("10.00", "MONTHLY", "2026-12-01", 3, "2026-11-01"));

        insertSubscription("10.00", "WEEKLY", "2026-12-01", 0, "2026-12-01");
    }

    // ---------- transactions idempotency ----------

    @Test
    void ayniKaynakVeTarihIcinIkinciOtomatikGiderYazilamaz() {
        insertTransaction(USER, BILL, "SUBSCRIPTION", 9L, "2026-12-01");
        assertThatThrownBy(() -> insertTransaction(USER, BILL, "SUBSCRIPTION", 9L, "2026-12-01"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_transactions_source_ref_date");

        insertTransaction(USER, BILL, "SUBSCRIPTION", 9L, "2027-01-01"); // sonraki dönem
        insertTransaction(USER, BILL, "BILL", 9L, "2026-12-01");         // başka kaynak, aynı ref id
        // MANUAL kayıtlarda source_ref_id NULL: NULL'lar UK'de eşit sayılmaz, aynı gün aynı kayıt serbest
        insertTransaction(USER, GROCERY, "MANUAL", null, "2026-12-01");
        insertTransaction(USER, GROCERY, "MANUAL", null, "2026-12-01");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM transactions", Integer.class)).isEqualTo(5);
    }

    // ---------- kategori kullanım kontrolü ----------

    @ParameterizedTest
    @ValueSource(strings = {"subscription", "bill", "budget"})
    void yalnizcaFaz3KaydindaKullanilanKategoriSilinmezPasiflesir(String usage) throws Exception {
        long category = insertUserCategory("Spor");
        switch (usage) {
            case "subscription" -> insertSubscription(category);
            case "bill" -> insertBill(category);
            default -> insertBudget(USER, category, "2026-12-01", "300.00");
        }
        assertThat(categoryRepository.isInUse(category)).isTrue();

        // Eskiden yalnızca transactions'a bakılıyordu: fiziksel silme FK hatasıyla 500 dönerdi
        mvc.perform(delete("/api/categories/" + category).header("Authorization", bearer(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DEACTIVATED"));
        assertThat(jdbc.queryForObject("SELECT active FROM categories WHERE id = ?", Boolean.class, category)).isFalse();
    }

    @Test
    void adminFaturadaKullanilanSistemKategorisiniPasiflestirir() throws Exception {
        insertBill(RENT);

        mvc.perform(delete("/api/admin/categories/" + RENT).header("Authorization", bearer(1L, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DEACTIVATED"));
    }

    @Test
    void kullanilmayanKategoriSilinir() throws Exception {
        long category = insertUserCategory("Boş");
        assertThat(categoryRepository.isInUse(category)).isFalse();

        mvc.perform(delete("/api/categories/" + category).header("Authorization", bearer(USER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DELETED"));
    }

    // ---------- entity eşlemeleri ----------

    @Test
    void entityEslemeleriVarsayilanDegerleriOkur() {
        insertSubscription(GROCERY);
        insertBill(BILL);
        insertBudget(USER, null, "2026-12-01", "5000.00");

        Subscription subscription = subscriptionRepository.findAll().getFirst();
        assertThat(subscription.getBillingCycle()).isEqualTo(BillingCycle.MONTHLY);
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(subscription.getCurrency()).isEqualTo("TRY");
        assertThat(subscription.getReminderDaysBefore()).isEqualTo(3);
        assertThat(subscription.isAutoCreateExpense()).isTrue();
        assertThat(subscription.getVersion()).isZero();
        assertThat(subscription.getEndDate()).isNull();

        Bill bill = billRepository.findAll().getFirst();
        assertThat(bill.getStatus()).isEqualTo(BillStatus.PENDING);
        assertThat(bill.getRecurrence()).isEqualTo(BillRecurrence.NONE);
        assertThat(bill.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 20));
        assertThat(bill.getPaidTransactionId()).isNull();

        Budget budget = budgetRepository.findAll().getFirst();
        assertThat(budget.getCategory()).isNull();
        assertThat(budget.getPeriod()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(budget.getLimitAmount()).isEqualByComparingTo("5000.00");
        assertThat(budget.getAlertThreshold()).isEqualTo(80);
        assertThat(budget.getLastAlertLevel()).isZero();
    }

    // ---------- yardımcılar ----------

    private long insertUserCategory(String name) {
        jdbc.update("""
                INSERT INTO categories (user_id, name, type, created_at, updated_at)
                VALUES (?, ?, 'EXPENSE', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER, name);
        return jdbc.queryForObject("SELECT id FROM categories WHERE user_id = ? AND name = ?", Long.class, USER, name);
    }

    private void insertBudget(long userId, Long categoryId, String period, String limit) {
        jdbc.update("""
                INSERT INTO budgets (user_id, category_id, period, limit_amount, created_at, updated_at)
                VALUES (?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                userId, categoryId, period, new BigDecimal(limit));
    }

    private void insertBill(long categoryId) {
        jdbc.update("""
                INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, created_at, updated_at)
                VALUES (?, ?, 'Elektrik', 450.00, '2026-12-20', 20, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                USER, categoryId);
    }

    private void insertBill(String status, String paidDate, Long paidTransactionId) {
        jdbc.update("""
                INSERT INTO bills (user_id, category_id, name, amount, due_date, due_day, status, paid_date,
                    paid_transaction_id, paid_amount, created_at, updated_at)
                VALUES (?, ?, 'Elektrik', 450.00, '2026-12-20', 20, ?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                // V4: ödenen tutar ödeme tarihiyle birlikte dolar
                USER, BILL, status, paidDate, paidTransactionId, paidDate != null ? "450.00" : null);
    }

    private void insertSubscription(long categoryId) {
        jdbc.update("""
                INSERT INTO subscriptions (user_id, category_id, name, amount, billing_cycle, start_date,
                    next_billing_date, created_at, updated_at)
                VALUES (?, ?, 'Netflix', 229.99, 'MONTHLY', '2026-12-01', '2026-12-01',
                    UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", USER, categoryId);
    }

    /** start_date sabit 2026-12-01. */
    private void insertSubscription(String amount, String cycle, String nextBillingDate, int reminderDays,
                                    String endDate) {
        jdbc.update("""
                INSERT INTO subscriptions (user_id, category_id, name, amount, billing_cycle, start_date,
                    next_billing_date, end_date, reminder_days_before, created_at, updated_at)
                VALUES (?, ?, 'Netflix', ?, ?, '2026-12-01', ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                USER, GROCERY, new BigDecimal(amount), cycle, nextBillingDate, endDate, reminderDays);
    }

    private long insertTransaction(long userId, long categoryId, String source, Long sourceRefId, String date) {
        jdbc.update("""
                INSERT INTO transactions (user_id, category_id, type, amount, transaction_date, payment_method, source,
                    source_ref_id, created_at, updated_at)
                VALUES (?, ?, 'EXPENSE', 100.00, ?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                userId, categoryId, date, "MANUAL".equals(source) ? "CASH" : null, source, sourceRefId);
        return jdbc.queryForObject("SELECT MAX(id) FROM transactions", Long.class);
    }
}
