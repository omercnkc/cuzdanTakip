package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.budget.repository.CategoryRepository;
import com.cuzdan.budget.repository.TransactionRepository;
import com.cuzdan.budget.support.AbstractIntegrationTest;
import com.cuzdan.budget.entity.TransactionType;
import java.math.BigDecimal;
import java.sql.SQLException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Veritabanının son savunma hattı (V1 migration) ve yalnızca gerçek MySQL'de doğrulanabilen sorgular:
 * uygulama katmanı atlansa bile bozuk veri yazılamamalı.
 */
class SchemaConstraintsIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private TransactionRepository transactionRepository;
    @Autowired
    private CategoryRepository categoryRepository;

    @Test
    void seedOnIkiAktifSistemKategorisiVeTekKorunanKod() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE user_id IS NULL AND active", Integer.class))
                .isEqualTo(SYSTEM_CATEGORY_COUNT);
        assertThat(jdbc.queryForObject("SELECT id FROM categories WHERE code = 'GROUP_EXPENSE'", Long.class))
                .isEqualTo(GROUP_EXPENSE);
    }

    @Test
    void sistemKategorisiAdiBuyukKucukHarfDuyarsizBenzersiz() {
        // owner_id (COALESCE(user_id,0)) olmasa NULL'lar unique index'te çakışmaz, aynı ad ikinci kez eklenirdi
        assertThatThrownBy(() -> insertCategory(null, "MARKET", "EXPENSE", "#000000"))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertCategory(null, "Market", "INCOME", "#000000");   // farklı tip serbest
    }

    @Test
    void kullaniciKategorisiTurkceKarakterlerdeDeBenzersiz() {
        insertCategory(4001L, "İçecek", "EXPENSE", "#000000");
        assertThatThrownBy(() -> insertCategory(4001L, "içecek", "EXPENSE", "#000000"))
                .isInstanceOf(DataIntegrityViolationException.class);
        insertCategory(4002L, "içecek", "EXPENSE", "#000000"); // başka kullanıcı serbest
    }

    @Test
    void gecersizRenkVeKodluKullaniciKategorisiReddedilir() {
        assertCheckViolated("ck_categories_color", () -> insertCategory(4001L, "Renk", "EXPENSE", "red"));
        assertCheckViolated("ck_categories_code_system", () -> jdbc.update("""
                INSERT INTO categories (user_id, code, name, type, created_at, updated_at)
                VALUES (4001, 'MY_CODE', 'Kodlu', 'EXPENSE', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))"""));
    }

    @Test
    void islemKisitlari() {
        // tutar > 0
        assertCheckViolated("ck_transactions_amount", () -> insertTransaction("0.00", "MANUAL", null, "CASH"));
        // MANUAL kaydın kaynak referansı olamaz; otomatik kaydın olmalı
        assertCheckViolated("ck_transactions_source_ref", () -> insertTransaction("1.00", "MANUAL", 5L, "CASH"));
        assertCheckViolated("ck_transactions_source_ref", () -> insertTransaction("1.00", "GROUP", null, null));
        // tanımsız ödeme yöntemi
        assertCheckViolated("ck_transactions_payment_method", () -> insertTransaction("1.00", "MANUAL", null, "CRYPTO"));
        insertTransaction("1.00", "GROUP", 7L, null);
    }

    @Test
    void silinmisIslemKullanimSayilirAmaListelerdeGorunmez() {
        insertTransaction("10.00", "MANUAL", null, "CASH");
        jdbc.update("UPDATE transactions SET deleted_at = UTC_TIMESTAMP(6)");

        // @SQLRestriction: JPA sorguları silinmiş kaydı görmez
        assertThat(transactionRepository.findAll()).isEmpty();
        // Native sorgu kısıtlamayı atlar: geçmiş kayıtların kategorisi fiziksel silinmemeli (pasifleşir)
        assertThat(transactionRepository.existsByCategoryIdIncludingDeleted(GROCERY)).isTrue();
        assertThat(transactionRepository.existsByCategoryIdIncludingDeleted(BILL)).isFalse();
    }

    @Test
    void sistemKategoriSorgulariKullaniciKategorileriniDislar() {
        insertCategory(4001L, "Kahve", "EXPENSE", "#000000");
        Long userCategory = jdbc.queryForObject("SELECT id FROM categories WHERE user_id = 4001", Long.class);

        assertThat(categoryRepository.findSystem()).hasSize(SYSTEM_CATEGORY_COUNT);
        assertThat(categoryRepository.findSystemById(userCategory)).isEmpty();
        assertThat(categoryRepository.findSystemByTypeAndName(
                TransactionType.EXPENSE, "market")).isPresent();
        assertThat(categoryRepository.findVisibleTo(4002L))
                .extracting(c -> c.getId()).doesNotContain(userCategory);
    }

    /**
     * MySQL CHECK ihlali (hata 3819, SQLState HY000) Spring'in hata çevirisinde DataIntegrityViolationException'a
     * eşlenmez, UncategorizedSQLException olarak gelir. Bu yüzden MySQL hata kodu ve kısıt adı birlikte kontrol edilir:
     * böylece beklenen kısıtın devreye girdiği de doğrulanır.
     */
    private static void assertCheckViolated(String constraint, ThrowingCallable insert) {
        assertThatThrownBy(insert)
                .rootCause()
                .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getErrorCode()).isEqualTo(3819))
                .hasMessageContaining(constraint);
    }

    private void insertCategory(Long userId, String name, String type, String color) {
        jdbc.update("""
                INSERT INTO categories (user_id, name, type, color, created_at, updated_at)
                VALUES (?, ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""", userId, name, type, color);
    }

    private void insertTransaction(String amount, String source, Long sourceRefId, String paymentMethod) {
        jdbc.update("""
                INSERT INTO transactions (user_id, category_id, type, amount, transaction_date, payment_method, source,
                    source_ref_id, created_at, updated_at)
                VALUES (4001, ?, 'EXPENSE', ?, '2026-12-01', ?, ?, ?, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6))""",
                GROCERY, new BigDecimal(amount), paymentMethod, source, sourceRefId);
    }
}
