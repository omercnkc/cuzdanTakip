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

    public boolean isPending() {
        return status == InvitationStatus.PENDING;
    }

    /** Süre sınırı dahil değil: expiresAt anında davet artık geçersizdir (job da {@code <=} ile işaretler). */
    public boolean isExpired(Instant now) {
        return !expiresAt.isAfter(now);
    }

    /**
     * Davet bu kullanıcıya mı? Kayıtlıyken gönderildiyse kullanıcı id'si, kayıtsız bir e-postaya gönderildiyse
     * e-posta eşleşir (kullanıcı sonradan o e-postayla kayıt olmuştur).
     */
    public boolean isAddressedTo(Long userId, String email) {
        return inviteeUserId != null ? inviteeUserId.equals(userId) : inviteeEmail.equals(email);
    }

    public void accept(Long userId, Instant now) {
        this.inviteeUserId = userId;
        respond(InvitationStatus.ACCEPTED, now);
    }

    public void reject(Long userId, Instant now) {
        this.inviteeUserId = userId;
        respond(InvitationStatus.REJECTED, now);
    }

    public void cancel(Instant now) {
        respond(InvitationStatus.CANCELLED, now);
    }

    public void expire(Instant now) {
        respond(InvitationStatus.EXPIRED, now);
    }

    /** Şemadaki CHECK: PENDING dışındaki her durumda yanıt anı dolu. */
    private void respond(InvitationStatus newStatus, Instant now) {
        this.status = newStatus;
        this.respondedAt = now;
    }
}
