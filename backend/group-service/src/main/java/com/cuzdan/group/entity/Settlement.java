package com.cuzdan.group.entity;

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
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Borç kapatma: borçlu ({@code fromUserId}) "ödedim" der, alacaklı ({@code toUserId}) onaylar ya da reddeder (5.10).
 * Bakiyeye yalnızca CONFIRMED etki eder. {@code version}: onay ve ret aynı anda gelirse ikincisi çakışma alır.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "settlements")
public class Settlement extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false, updatable = false)
    private ExpenseGroup group;

    @Column(name = "from_user_id", nullable = false, updatable = false)
    private Long fromUserId;

    @Column(name = "to_user_id", nullable = false, updatable = false)
    private Long toUserId;

    @Column(nullable = false, precision = 15, scale = 2, updatable = false)
    private BigDecimal amount;

    @Column(length = 255)
    private String note;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private SettlementStatus status;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Version
    private long version;

    public Settlement(ExpenseGroup group, Long fromUserId, Long toUserId, BigDecimal amount, String note) {
        this.group = group;
        this.fromUserId = fromUserId;
        this.toUserId = toUserId;
        this.amount = Money.normalize(amount);
        this.note = note;
        this.status = SettlementStatus.PENDING;
    }

    public boolean isPending() {
        return status == SettlementStatus.PENDING;
    }

    /** Alacaklı parayı aldığını onaylar: bundan sonra bakiyeye girer. */
    public void confirm(Instant now) {
        this.status = SettlementStatus.CONFIRMED;
        this.confirmedAt = now;
    }

    /** Alacaklı reddeder: bakiyeye hiç girmez, kayıt geçmişte kalır. */
    public void reject() {
        this.status = SettlementStatus.REJECTED;
    }
}
