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
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Vadeli fatura (plan §7.2). Faz 3.1'de yalnızca tablo eşlemesi; ödeme ve durum geçişleri 3.4'te.
 * Şemadaki ck_bills_paid_consistency: PAID ise paidDate ve paidTransactionId dolu, değilse ikisi de boş.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "bills")
public class Bill extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private BillStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private BillRecurrence recurrence;

    /** Ödenince oluşan gider kaydı (transactions.id, source = BILL). Yalnızca id: kayıt soft delete edilebilir. */
    @Column(name = "paid_transaction_id")
    private Long paidTransactionId;

    @Column(name = "paid_date")
    private LocalDate paidDate;

    /** İyimser kilit: "Öde" iki kez gönderilirse ikinci istek OptimisticLockException alır. */
    @Version
    @Column(nullable = false)
    private long version;
}
