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
 * Düzenli abonelik (plan §7.2). Faz 3.1'de yalnızca tablo eşlemesi; oluşturma, durum geçişleri ve
 * ücretlendirme 3.3 / 3.8'de eklenir. Enum kolonları VARCHAR + CHECK olduğu için @JdbcTypeCode(VARCHAR):
 * Hibernate'in MySQL için varsayılanı ENUM tipidir ve ddl-auto=validate onu reddederdi.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "subscriptions")
public class Subscription extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "billing_cycle", nullable = false, length = 10)
    private BillingCycle billingCycle;

    /** Ay sonu kuralının çapası: sonraki tarihler bu günün ayına göre hesaplanır (3.2). */
    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "next_billing_date", nullable = false)
    private LocalDate nextBillingDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "reminder_days_before", nullable = false)
    private int reminderDaysBefore;

    @Column(name = "auto_create_expense", nullable = false)
    private boolean autoCreateExpense;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private SubscriptionStatus status;

    /** İyimser kilit: job ile kullanıcı aynı anda değiştirirse ikinci yazma OptimisticLockException alır. */
    @Version
    @Column(nullable = false)
    private long version;
}
