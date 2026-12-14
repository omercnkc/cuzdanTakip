package com.cuzdan.auth.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA için; uygulama kodu fabrika metodunu kullanır
@Entity
@Table(name = "users")
public class User extends BaseEntity {

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "first_name", nullable = false, length = 50)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 50)
    private String lastName;

    // VARCHAR olarak eşlenir (Hibernate MySQL'de varsayılan olarak ENUM tipi bekler; şema VARCHAR + CHECK)
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private Role role;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "default_currency", nullable = false, length = 3)
    private String defaultCurrency;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    public static User create(String email, String passwordHash, String firstName, String lastName, Role role) {
        User user = new User();
        user.setEmail(email);
        user.passwordHash = passwordHash;
        user.firstName = firstName.trim();
        user.lastName = lastName.trim();
        user.role = role;
        user.status = UserStatus.ACTIVE;
        user.defaultCurrency = "TRY";
        return user;
    }

    /** Profil güncelleme (PUT /api/users/me). Adlar create() ile aynı şekilde kırpılır. */
    public void updateProfile(String firstName, String lastName) {
        this.firstName = firstName.trim();
        this.lastName = lastName.trim();
    }

    /** @param newPasswordHash BCrypt hash'i; düz şifre asla entity'ye gelmez */
    public void changePassword(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
    }

    /** Hesap kapatma (DELETE /api/users/me): kayıt silinmez, giriş ve refresh USER_DEACTIVATED ile reddedilir. */
    public void deactivate() {
        this.status = UserStatus.PASSIVE;
    }

    /** Admin engellemesi (Faz 7.1): giriş ve refresh USER_BANNED ile reddedilir. */
    public void ban() {
        this.status = UserStatus.BANNED;
    }

    /** Admin engeli kaldırır. Kapatılmış hesap (PASSIVE) bununla açılmaz; servis bunu önceden reddeder. */
    public void activate() {
        this.status = UserStatus.ACTIVE;
    }

    public void changeRole(Role role) {
        this.role = role;
    }

    public void recordLogin(Instant at) {
        this.lastLoginAt = at;
    }

    /** E-posta her zaman normalleştirilmiş (kırpılmış, küçük harf) saklanır. */
    public void setEmail(String email) {
        this.email = normalizeEmail(email);
    }

    /**
     * Locale.ROOT bilinçli seçildi: Türkçe locale'de "I".toLowerCase() → "ı" olur ve
     * "ILKER@x.com" yanlışlıkla "ılker@x.com" olarak saklanırdı.
     */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
