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
 * E-posta ile grup daveti (7 gün geçerli). Davet edilen kayıtlı değilse {@code inviteeUserId} boştur; kullanıcı
 * kayıt olunca e-postadan eşleşir (5.5). Aynı gruba aynı e-postaya tek bekleyen davet kuralı veritabanındaki
 * {@code pending_email} üretilmiş kolonuyla korunur (burada eşlenmez).
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "group_invitations")
public class GroupInvitation extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "group_id", nullable = false, updatable = false)
    private ExpenseGroup group;

    @Column(name = "inviter_id", nullable = false, updatable = false)
    private Long inviterId;

    @Column(name = "invitee_email", nullable = false, length = 255, updatable = false)
    private String inviteeEmail;

    @Column(name = "invitee_user_id")
    private Long inviteeUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 10)
    private InvitationStatus status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    public GroupInvitation(ExpenseGroup group, Long inviterId, String inviteeEmail, Long inviteeUserId,
                           Instant expiresAt) {
        this.group = group;
        this.inviterId = inviterId;
        this.inviteeEmail = inviteeEmail;
        this.inviteeUserId = inviteeUserId;
        this.status = InvitationStatus.PENDING;
        this.expiresAt = expiresAt;
    }
}
