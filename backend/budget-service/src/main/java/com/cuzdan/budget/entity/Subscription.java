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
import com.cuzdan.budget.service.BillingDates;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Düzenli abonelik (plan §7.2). Oluşturma, güncelleme ve durum geçişleri burada (3.3); ücretlendirmeyi
 * SubscriptionCharger (3.8) {@link #advance()} ile yapar.
 * <p>
 * {@code nextBillingDate} her zaman {@link BillingDates} ile çapadan ({@code startDate}) hesaplanır; geçmiş
 * dönemler geriye dönük ücretlendirilmez (oluşturma ve "devam et" ilk ödemeyi bugüne ya da sonrasına koyar).
 * <p>
 * Durum geçiş kuralları (ACTIVE ⇄ PAUSED, ikisinden de CANCELLED; CANCELLED son durum) serviste denetlenir. Enum kolonları VARCHAR + CHECK olduğu için @JdbcTypeCode(VARCHAR):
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

    /** Ay sonu kuralının çapası: sonraki tarihler bu güne göre hesaplanır (31 Oca → 28 Şub → 31 Mar). */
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

    public static Subscription create(Long userId, Category category, String name, BigDecimal amount,
                                      BillingCycle billingCycle, LocalDate startDate, LocalDate endDate,
                                      int reminderDaysBefore, boolean autoCreateExpense, LocalDate today) {
        Subscription subscription = new Subscription();
        subscription.userId = userId;
        subscription.currency = Transaction.DEFAULT_CURRENCY;
        subscription.status = SubscriptionStatus.ACTIVE;
        subscription.apply(category, name, amount, billingCycle, startDate, endDate, reminderDaysBefore,
                autoCreateExpense);
        subscription.reschedule(today);
        return subscription;
    }

    /**
     * Periyot ya da başlangıç tarihi değişirse sonraki ödeme yeni çapaya göre yeniden hesaplanır.
     * Değişmezse tarih korunur: job'un henüz işlemediği (bugüne düşen) bir ödeme atlanmasın.
     */
    public void update(Category category, String name, BigDecimal amount, BillingCycle billingCycle,
                       LocalDate startDate, LocalDate endDate, int reminderDaysBefore, boolean autoCreateExpense,
                       LocalDate today) {
        boolean scheduleChanged = billingCycle != this.billingCycle || !startDate.equals(this.startDate);
        apply(category, name, amount, billingCycle, startDate, endDate, reminderDaysBefore, autoCreateExpense);
        if (scheduleChanged) {
            reschedule(today);
        }
    }

    public void pause() {
        this.status = SubscriptionStatus.PAUSED;
    }

    /** Durdurulduğu sürede kaçan dönemler ücretlendirilmez: ilk ödeme bugün ya da sonraki dönem günü. */
    public void resume(LocalDate today) {
        this.status = SubscriptionStatus.ACTIVE;
        reschedule(today);
    }

    public void cancel() {
        this.status = SubscriptionStatus.CANCELLED;
    }

    /** Sıradaki ödeme işlendi: tarih çapadan bir dönem ileri alınır (31 Oca → 28 Şub → 31 Mar). */
    public void advance() {
        this.nextBillingDate = BillingDates.nextBillingDateAfter(startDate, billingCycle, nextBillingDate);
    }

    /** Bitiş tarihi verilen günden önce mi (o gün artık ödeme yapılmaz). */
    public boolean hasEndedBefore(LocalDate date) {
        return endDate != null && endDate.isBefore(date);
    }

    /** Yıllık maliyet: tutar × yıldaki dönem sayısı (tam sayı çarpımı, kuruş kaybı yok). */
    public BigDecimal getYearlyCost() {
        return amount.multiply(BigDecimal.valueOf(billingCycle.periodsPerYear()));
    }

    /** Aylığa normalize maliyet = yıllık / 12, kuruşa yuvarlanır (haftalık 100 TL → 433,33 TL). */
    public BigDecimal getMonthlyCost() {
        return toMonthly(getYearlyCost());
    }

    public static BigDecimal toMonthly(BigDecimal yearly) {
        return yearly.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_UP);
    }

    private void reschedule(LocalDate today) {
        this.nextBillingDate = BillingDates.firstBillingDateOnOrAfter(startDate, billingCycle, today);
    }

    private void apply(Category category, String name, BigDecimal amount, BillingCycle billingCycle,
                       LocalDate startDate, LocalDate endDate, int reminderDaysBefore, boolean autoCreateExpense) {
        this.category = category;
        this.name = name.trim();
        // Doğrulama en fazla 2 ondalık haneye izin verir; setScale yalnızca 229.9 → 229.90 biçimini sabitler
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.billingCycle = billingCycle;
        this.startDate = startDate;
        this.endDate = endDate;
        this.reminderDaysBefore = reminderDaysBefore;
        this.autoCreateExpense = autoCreateExpense;
    }
}
