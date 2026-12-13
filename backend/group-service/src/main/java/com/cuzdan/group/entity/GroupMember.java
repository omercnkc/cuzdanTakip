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
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Grup üyeliği. Ad ve e-posta, auth-service'teki kullanıcının kopyasıdır (her listede servise gitmemek için;
 * {@code user.updated} olayıyla güncellenir).
 * <p>
 * (group_id, user_id) tekil: ayrılıp yeniden katılan kullanıcı aynı satırı yeniden etkinleştirir. Grupta tek aktif
 * OWNER kuralı veritabanındaki {@code active_owner_group_id} üretilmiş kolonuyla korunur; o kolon burada eşlenmez
 * (değerini MySQL hesaplar, yazılamaz).
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "group_members")
public class GroupMember extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false, updatable = false)
    private ExpenseGroup group;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private MemberRole role;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(nullable = false, length = 255)
    private String email;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 15)
    private MemberStatus status;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt;

    public GroupMember(ExpenseGroup group, Long userId, MemberRole role, String displayName, String email,
                       Instant joinedAt) {
        this.group = group;
        this.userId = userId;
        this.role = role;
        this.displayName = displayName;
        this.email = email;
        this.status = MemberStatus.ACTIVE;
        this.joinedAt = joinedAt;
    }

    /**
     * Ayrılmış (LEFT) üye yeniden katılır: aynı satır etkinleşir, böylece geçmiş harcamalar tek kimlikte kalır.
     * Ad/e-posta kopyası katılma anındaki haliyle tazelenir.
     */
    public void rejoin(String displayName, String email, Instant joinedAt) {
        this.role = MemberRole.MEMBER;
        this.status = MemberStatus.ACTIVE;
        this.displayName = displayName;
        this.email = email;
        this.joinedAt = joinedAt;
    }

    /** Ayrılma ve çıkarılma ikisi de LEFT: satır kalır, geçmiş harcamalarda ad görünmeye devam eder. */
    public void leave() {
        this.status = MemberStatus.LEFT;
    }

    /** user.updated (6.5): auth-service'teki ad/e-posta değişti; geçmiş harcamalarda da yeni ad görünür. */
    public void updateContact(String displayName, String email) {
        this.displayName = displayName;
        this.email = email;
    }

    /**
     * user.deactivated (6.5): hesap kapatıldı. Satır kalır (geçmiş harcamalarda ad görünür); OWNER rolü bırakılır,
     * sahipliği devralacak üye ayrıca yükseltilir.
     */
    public void deactivateUser() {
        this.status = MemberStatus.USER_PASSIVE;
        this.role = MemberRole.MEMBER;
    }

    public boolean isActive() {
        return status == MemberStatus.ACTIVE;
    }

    public boolean isOwner() {
        return role == MemberRole.OWNER;
    }

    public void promoteToOwner() {
        this.role = MemberRole.OWNER;
    }

    public void demoteToMember() {
        this.role = MemberRole.MEMBER;
    }
}
