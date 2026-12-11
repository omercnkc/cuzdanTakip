package com.cuzdan.budget.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Aylık bütçe limiti (plan §7.2). {@code category == null} ise o ayın toplam bütçesidir.
 * Faz 3.1'de yalnızca tablo eşlemesi; CRUD 3.5'te, eşik kontrolü 3.6'da.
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
}
