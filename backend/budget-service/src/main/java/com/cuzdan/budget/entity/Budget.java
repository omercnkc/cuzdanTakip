package com.cuzdan.budget.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Aylık bütçe limiti (plan §7.2). {@code category == null} ise o ayın toplam bütçesidir.
 * Kategori ve dönem oluşturulduktan sonra değişmez (başka ayın / kategorinin bütçesi ayrı kayıttır);
 * yalnızca limit ve uyarı eşiği güncellenir. Eşik kontrolü 3.6'da.
 * <p>
 * Şemadaki {@code category_key} (COALESCE(category_id, 0)) kolonu yalnızca tekillik kısıtı içindir, eşlenmez.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "budgets")
public class Budget extends BaseEntity {

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** null = toplam bütçe. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", updatable = false)
    private Category category;

    /** Ayın 1'i (DB'de CHECK ile zorunlu). */
    @Column(nullable = false, updatable = false)
    private LocalDate period;

    @Column(name = "limit_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal limitAmount;

    /** Uyarı yüzdesi (varsayılan 80); %100 ayrıca uyarılır. */
    @Column(name = "alert_threshold", nullable = false)
    private int alertThreshold;

    /** Son gönderilen uyarı yüzdesi; 0 = henüz yok. Aynı uyarının tekrar gitmesini engeller (3.6). */
    @Column(name = "last_alert_level", nullable = false)
    private int lastAlertLevel;

    /** Kategori bütçesi için GİDER kategorisi, toplam bütçe için null. */
    public static Budget create(Long userId, Category category, YearMonth period, BigDecimal limitAmount,
                                int alertThreshold) {
        Budget budget = new Budget();
        budget.userId = userId;
        budget.category = category;
        budget.period = period.atDay(1);
        budget.apply(limitAmount, alertThreshold);
        return budget;
    }

    /**
     * Limit ya da eşik değişince gönderilmiş uyarı seviyesi sıfırlanır: yeni limitle %80'e yeniden ulaşılırsa
     * kullanıcı tekrar uyarılmalı (eski limitin uyarısı yeni limit için anlamsız).
     */
    public void update(BigDecimal limitAmount, int alertThreshold) {
        apply(limitAmount, alertThreshold);
        this.lastAlertLevel = 0;
    }

    /** Eşik kontrolü (3.6): gönderilen son uyarı seviyesi; harcama düşünce de indirilir (yeniden uyarılabilsin). */
    public void setLastAlertLevel(int level) {
        this.lastAlertLevel = level;
    }

    /** Aynı kategori, limit ve eşikle başka ayın bütçesi; uyarı geçmişi taşınmaz. */
    public Budget copyTo(YearMonth target) {
        return create(userId, category, target, limitAmount, alertThreshold);
    }

    public YearMonth getPeriodMonth() {
        return YearMonth.from(period);
    }

    /** Toplam bütçe ise 0, değilse kategori id'si (DB'deki category_key ile aynı anahtar). */
    public long categoryKey() {
        return category == null ? 0L : category.getId();
    }

    private void apply(BigDecimal limitAmount, int alertThreshold) {
        // Doğrulama en fazla 2 ondalık haneye izin verir; setScale yalnızca 5000 → 5000.00 biçimini sabitler
        this.limitAmount = limitAmount.setScale(2, RoundingMode.UNNECESSARY);
        this.alertThreshold = alertThreshold;
    }
}
