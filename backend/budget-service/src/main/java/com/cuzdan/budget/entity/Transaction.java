package com.cuzdan.budget.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.type.SqlTypes;

/**
 * Gelir veya gider kaydı (plan §7.2; gelir ve gider tek tabloda, {@code type} ile ayrılır).
 * <p>
 * Soft delete: {@code @SQLRestriction} sayesinde bu entity üzerinden yapılan her sorguya
 * {@code deleted_at is null} eklenir. Silinmiş kayıtlar listede, filtrede ve raporlarda görünmez.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA için; uygulama kodu fabrika metodunu kullanır
@Entity
@Table(name = "transactions")
@SQLRestriction("deleted_at is null")
public class Transaction extends BaseEntity {

    /** MVP'de tek para birimi (plan K3); kolon ileride çoklu birim için hazır. */
    public static final String DEFAULT_CURRENCY = "TRY";

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private TransactionType type;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 255)
    private String description;

    @Column(name = "transaction_date", nullable = false)
    private LocalDate transactionDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "payment_method", length = 20)
    private PaymentMethod paymentMethod;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20, updatable = false)
    private TransactionSource source;

    /** İlgili abonelik / fatura / grup harcaması id'si; MANUAL kayıtta null (DB CHECK ile zorunlu). */
    @Column(name = "source_ref_id", updatable = false)
    private Long sourceRefId;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Kullanıcının API üzerinden girdiği kayıt (source = MANUAL). */
    public static Transaction createManual(Long userId, Category category, TransactionType type, BigDecimal amount,
                                           LocalDate transactionDate, String description, PaymentMethod paymentMethod) {
        Transaction transaction = new Transaction();
        transaction.userId = userId;
        transaction.source = TransactionSource.MANUAL;
        transaction.currency = DEFAULT_CURRENCY;
        transaction.apply(category, type, amount, transactionDate, description, paymentMethod);
        return transaction;
    }

    /**
     * Fatura ödemesiyle oluşan gider (source = BILL, sourceRefId = fatura id'si). Kategori faturanınkidir;
     * sonradan pasifleşmiş olsa bile ödeme kaydı o kategoride kalır.
     */
    public static Transaction createForBill(Long userId, Long billId, Category category, BigDecimal amount,
                                            LocalDate paidDate, String billName, PaymentMethod paymentMethod) {
        Transaction transaction = new Transaction();
        transaction.userId = userId;
        transaction.source = TransactionSource.BILL;
        transaction.sourceRefId = billId;
        transaction.currency = DEFAULT_CURRENCY;
        transaction.apply(category, TransactionType.EXPENSE, amount, paidDate, billName, paymentMethod);
        return transaction;
    }

    /**
     * Abonelik job'unun ürettiği gider (source = SUBSCRIPTION, sourceRefId = abonelik id'si). Tarih, ödemenin
     * gerçekten düştüğü gündür (job geç çalışıp telafi etse de); açıklama abonelik adıdır.
     */
    public static Transaction createForSubscription(Long userId, Long subscriptionId, Category category,
                                                    BigDecimal amount, LocalDate billingDate, String name) {
        Transaction transaction = new Transaction();
        transaction.userId = userId;
        transaction.source = TransactionSource.SUBSCRIPTION;
        transaction.sourceRefId = subscriptionId;
        transaction.currency = DEFAULT_CURRENCY;
        transaction.apply(category, TransactionType.EXPENSE, amount, billingDate, name, null);
        return transaction;
    }

    /** Kaynak ve sahip değişmez; düzenlenebilirlik kontrolü serviste yapılır. */
    public void update(Category category, TransactionType type, BigDecimal amount, LocalDate transactionDate,
                       String description, PaymentMethod paymentMethod) {
        apply(category, type, amount, transactionDate, description, paymentMethod);
    }

    public void softDelete(Instant at) {
        this.deletedAt = at;
    }

    public boolean isEditable() {
        return source.isUserEditable();
    }

    private void apply(Category category, TransactionType type, BigDecimal amount, LocalDate transactionDate,
                       String description, PaymentMethod paymentMethod) {
        this.category = category;
        this.type = type;
        // Doğrulama en fazla 2 ondalık haneye izin verir; setScale yalnızca 845.5 → 845.50 biçimini sabitler
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.transactionDate = transactionDate;
        this.description = normalizeDescription(description);
        this.paymentMethod = paymentMethod;
    }

    private static String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
