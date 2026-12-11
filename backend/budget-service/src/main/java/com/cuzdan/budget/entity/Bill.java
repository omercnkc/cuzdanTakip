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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Vadeli fatura (plan §7.2).
 * <ul>
 *   <li>Ödenmemiş faturanın durumu son ödeme tarihinden türetilir: geçmişse OVERDUE, değilse PENDING.
 *       Oluşturma ve güncelleme bunu hemen uygular; gece BillOverdueJob (3.8) günü dönen faturaları işler.</li>
 *   <li>PAID son durumdur: ödenmiş fatura güncellenemez, tekrar ödenemez (servis 409 verir).</li>
 *   <li>MONTHLY faturanın sonraki ayı {@code dueDay} çapasıyla açılır (31 Oca → 28 Şub → 31 Mar).</li>
 * </ul>
 * Şemadaki ck_bills_paid_consistency: PAID ise paidDate, paidTransactionId ve paidAmount dolu, değilse üçü de boş.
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

    /** Kullanıcının seçtiği son ödeme günü (1–31); dueDate = min(dueDay, ayın gün sayısı). */
    @Column(name = "due_day", nullable = false)
    private int dueDay;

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

    /** Gerçekte ödenen tutar; fatura tutarından farklı olabilir. */
    @Column(name = "paid_amount", precision = 15, scale = 2)
    private BigDecimal paidAmount;

    /** İyimser kilit: "Öde" iki kez gönderilirse ikinci istek OptimisticLockException alır. */
    @Version
    @Column(nullable = false)
    private long version;

    public static Bill create(Long userId, Category category, String name, BigDecimal amount, LocalDate dueDate,
                              BillRecurrence recurrence, LocalDate today) {
        Bill bill = new Bill();
        bill.userId = userId;
        bill.apply(category, name, amount, dueDate, recurrence, today);
        return bill;
    }

    /** Yalnızca ödenmemiş fatura (servis denetler). Son ödeme tarihi değişirse durum yeniden türetilir. */
    public void update(Category category, String name, BigDecimal amount, LocalDate dueDate,
                       BillRecurrence recurrence, LocalDate today) {
        apply(category, name, amount, dueDate, recurrence, today);
    }

    public void pay(BigDecimal paidAmount, LocalDate paidDate, Long transactionId) {
        this.status = BillStatus.PAID;
        this.paidAmount = paidAmount.setScale(2, RoundingMode.UNNECESSARY);
        this.paidDate = paidDate;
        this.paidTransactionId = transactionId;
    }

    /** Gece BillOverdueJob: son ödeme günü geçmiş, hâlâ ödenmemiş. */
    public void markOverdue() {
        this.status = BillStatus.OVERDUE;
    }

    public boolean isPaid() {
        return status == BillStatus.PAID;
    }

    /**
     * Bir sonraki ayın faturası: aynı ad, kategori, tutar (tahmini; kullanıcı gelince düzeltir) ve çapa günü.
     * Geç ödenen faturada yeni ayın son günü de geçmiş olabilir; o zaman doğrudan OVERDUE açılır.
     */
    public Bill nextMonth(LocalDate today) {
        Bill next = new Bill();
        next.userId = userId;
        next.category = category;
        next.name = name;
        next.amount = amount;
        next.recurrence = recurrence;
        next.dueDay = dueDay;
        next.dueDate = dueDateIn(YearMonth.from(dueDate).plusMonths(1), dueDay);
        next.status = unpaidStatus(next.dueDate, today);
        return next;
    }

    /** Ayda o gün yoksa ayın son günü: 31 → Şubat'ta 28/29, Nisan'da 30. */
    static LocalDate dueDateIn(YearMonth month, int dueDay) {
        return month.atDay(Math.min(dueDay, month.lengthOfMonth()));
    }

    private static BillStatus unpaidStatus(LocalDate dueDate, LocalDate today) {
        return dueDate.isBefore(today) ? BillStatus.OVERDUE : BillStatus.PENDING;
    }

    private void apply(Category category, String name, BigDecimal amount, LocalDate dueDate,
                       BillRecurrence recurrence, LocalDate today) {
        this.category = category;
        this.name = name.trim();
        // Doğrulama en fazla 2 ondalık haneye izin verir; setScale yalnızca 845.5 → 845.50 biçimini sabitler
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.dueDate = dueDate;
        this.dueDay = dueDate.getDayOfMonth();
        this.recurrence = recurrence;
        this.status = unpaidStatus(dueDate, today);
    }
}
