package com.cuzdan.group.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Ortak harcama ve kişi başı payları (aggregate: paylar harcamayla birlikte kaydedilir ve silinir).
 * Payların toplamının tutara eşit olması servis katmanında sağlanır (SplitCalculator, 5.7); veritabanı satırlar
 * arası toplam kontrolü yapamaz. Silme soft delete: {@code deletedAt} dolu harcama bakiyeye girmez.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "group_expenses")
public class GroupExpense extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false, updatable = false)
    private ExpenseGroup group;

    @Column(name = "paid_by_user_id", nullable = false)
    private Long paidByUserId;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false, length = 255)
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private ExpenseCategory category;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "split_type", nullable = false, length = 10)
    private SplitType splitType;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Version
    private long version;

    /** Paylar harcamanın parçası: harcamayla kaydedilir, listeden çıkarılan pay silinir (orphanRemoval). */
    @OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("userId")
    private List<ExpenseShare> shares = new ArrayList<>();

    public GroupExpense(ExpenseGroup group, Long paidByUserId, BigDecimal amount, String description,
                        ExpenseCategory category, LocalDate expenseDate, SplitType splitType, Long createdBy) {
        this.group = group;
        this.paidByUserId = paidByUserId;
        this.amount = Money.normalize(amount);
        this.currency = group.getCurrency();
        this.description = description;
        this.category = category;
        this.expenseDate = expenseDate;
        this.splitType = splitType;
        this.createdBy = createdBy;
    }

    /** Payı ekler ve iki yönlü ilişkinin iki ucunu birlikte kurar (yalnızca listeye eklemek FK'yi doldurmazdı). */
    public void addShare(Long userId, BigDecimal shareAmount, BigDecimal sharePercent) {
        shares.add(new ExpenseShare(this, userId, shareAmount, sharePercent));
    }

    public List<ExpenseShare> getShares() {
        return Collections.unmodifiableList(shares);
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    /** Düzenleme: grup, para birimi ve ekleyen değişmez; paylar {@link #replaceShares} ile ayrıca yazılır. */
    public void update(Long paidByUserId, BigDecimal amount, String description, ExpenseCategory category,
                       LocalDate expenseDate, SplitType splitType) {
        this.paidByUserId = paidByUserId;
        this.amount = Money.normalize(amount);
        this.description = description;
        this.category = category;
        this.expenseDate = expenseDate;
        this.splitType = splitType;
    }

    /**
     * Payları yeni listeyle eşitler: aynı kişinin satırı yerinde güncellenir, listede olmayanınki silinir, yeni
     * kişiye satır eklenir. "Hepsini sil, yeniden ekle" çalışmazdı: Hibernate flush sırasında INSERT'leri
     * DELETE'lerden önce çalıştırır, aynı kişinin yeni satırı UNIQUE(group_expense_id, user_id)'ye takılırdı.
     *
     * @param newShares kullanıcı → (tutar, yüzde); sırası korunmaz, okumada {@code @OrderBy("userId")} sıralar
     */
    public void replaceShares(Map<Long, ShareValues> newShares) {
        shares.removeIf(share -> !newShares.containsKey(share.getUserId()));
        Map<Long, ExpenseShare> existing = new HashMap<>();
        shares.forEach(share -> existing.put(share.getUserId(), share));
        newShares.forEach((userId, values) -> {
            ExpenseShare share = existing.get(userId);
            if (share != null) {
                share.change(values.amount(), values.percent());
            } else {
                addShare(userId, values.amount(), values.percent());
            }
        });
    }

    /** Soft delete: satır ve payları kalır, bakiye ve listeler {@code deleted_at IS NULL} ile süzer. */
    public void softDelete(Instant now) {
        this.deletedAt = now;
    }

    /** Bir payın değerleri; {@code percent} yalnızca PERCENTAGE'de dolu. */
    public record ShareValues(BigDecimal amount, BigDecimal percent) {
    }
}
