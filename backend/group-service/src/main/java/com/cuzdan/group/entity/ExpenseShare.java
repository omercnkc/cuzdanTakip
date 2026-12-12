package com.cuzdan.group.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Bir üyenin harcamadaki payı. {@code sharePercent} yalnızca PERCENTAGE bölüştürmede doludur; tutar her tipte
 * kuruşa yuvarlanmış haliyle saklanır (bakiye hesabı yalnızca tutarı kullanır).
 * Yalnızca {@link GroupExpense#addShare} ile oluşturulur.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "expense_shares")
public class ExpenseShare extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_expense_id", nullable = false, updatable = false)
    private GroupExpense expense;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(name = "share_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal shareAmount;

    @Column(name = "share_percent", precision = 5, scale = 2)
    private BigDecimal sharePercent;

    ExpenseShare(GroupExpense expense, Long userId, BigDecimal shareAmount, BigDecimal sharePercent) {
        this.expense = expense;
        this.userId = userId;
        this.shareAmount = shareAmount;
        this.sharePercent = sharePercent;
    }

    /** Harcama düzenlenince aynı kişinin payı yerinde güncellenir (bkz. GroupExpense#replaceShares). */
    void change(BigDecimal shareAmount, BigDecimal sharePercent) {
        this.shareAmount = shareAmount;
        this.sharePercent = sharePercent;
    }
}
