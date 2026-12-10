package com.cuzdan.budget.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Gelir/gider kategorisi (plan §7.2). {@code userId == null} ise sistem kategorisidir: herkes görür,
 * yalnızca admin değiştirir (Faz 2.6). Aksi halde yalnızca sahibine görünür.
 * <p>
 * Şemadaki {@code owner_id} (COALESCE(user_id, 0)) kolonu yalnızca tekillik kısıtı içindir, eşlenmez.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA için; uygulama kodu fabrika metodunu kullanır
@Entity
@Table(name = "categories")
public class Category extends BaseEntity {

    @Column(name = "user_id", updatable = false)
    private Long userId;

    /** Kodun ada bağlı kalmadan bulduğu sistem kategorileri için sabit anahtar (örn. GROUP_EXPENSE). */
    @Column(updatable = false, length = 50)
    private String code;

    @Column(nullable = false, length = 50)
    private String name;

    // Tip sonradan değişmez: bağlı işlemlerin tip uyumu bozulurdu
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10, updatable = false)
    private TransactionType type;

    @Column(nullable = false, length = 50)
    private String icon;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, length = 7)
    private String color;

    @Column(nullable = false)
    private boolean active;

    /** Kullanıcının kendi kategorisi. Ad kırpılır, renk büyük harfe çevrilir. */
    public static Category createForUser(Long userId, String name, TransactionType type, String icon, String color) {
        Category category = new Category();
        category.userId = userId;
        category.type = type;
        category.active = true;
        category.applyDetails(name, icon, color);
        return category;
    }

    /** Admin'in eklediği sistem kategorisi (user_id NULL). Kodu yoktur; kodlu kategoriler seed ile gelir. */
    public static Category createSystem(String name, TransactionType type, String icon, String color) {
        Category category = new Category();
        category.type = type;
        category.active = true;
        category.applyDetails(name, icon, color);
        return category;
    }

    public void update(String name, String icon, String color) {
        applyDetails(name, icon, color);
    }

    /** Silinmiş (pasif) kategori aynı adla tekrar eklenince yeniden kullanılır. */
    public void reactivate() {
        this.active = true;
    }

    /** Kullanılan kategori silinmek istenince: FK bozulmaz, geçmiş işlemler kategorisini korur. */
    public void deactivate() {
        this.active = false;
    }

    public boolean isSystem() {
        return userId == null;
    }

    public boolean isOwnedBy(Long userId) {
        return this.userId != null && this.userId.equals(userId);
    }

    private void applyDetails(String name, String icon, String color) {
        this.name = name.trim();
        this.icon = icon;
        this.color = normalizeColor(color);
    }

    private static String normalizeColor(String color) {
        return color.toUpperCase(java.util.Locale.ROOT);
    }
}
