package com.cuzdan.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Kullanıcının hangi bildirimleri almak istediği (plan §7.4). {@code user.registered} ile hepsi açık olarak açılır;
 * satırı olmayan kullanıcı için de aynı varsayılanlar geçerlidir ({@link #defaults}). Hesap kapatılınca
 * ({@code user.deactivated}) {@code deactivatedAt} dolar ve hiçbir bildirim üretilmez.
 */
@Entity
@Table(name = "notification_preferences")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationPreference {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "email_enabled", nullable = false)
    private boolean emailEnabled = true;

    @Column(name = "budget_alerts", nullable = false)
    private boolean budgetAlerts = true;

    @Column(name = "subscription_reminders", nullable = false)
    private boolean subscriptionReminders = true;

    @Column(name = "bill_reminders", nullable = false)
    private boolean billReminders = true;

    @Column(name = "group_updates", nullable = false)
    private boolean groupUpdates = true;

    @Column(name = "debt_reminders", nullable = false)
    private boolean debtReminders = true;

    @Column(name = "deactivated_at")
    private Instant deactivatedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    private NotificationPreference(Long userId, Instant now) {
        this.userId = userId;
        this.createdAt = now;
        this.updatedAt = now;
    }

    /** Her şey açık: kayıtta açılan satır ve satırı olmayan kullanıcı için kullanılan değerler. */
    public static NotificationPreference defaults(Long userId, Instant now) {
        return new NotificationPreference(userId, now);
    }

    public boolean isDeactivated() {
        return deactivatedAt != null;
    }

    public void deactivate(Instant now) {
        if (deactivatedAt == null) {
            deactivatedAt = now;
            updatedAt = now;
        }
    }

    /** PUT /api/notifications/preferences: hepsi birlikte değişir (kapatılamayan türler hariç). */
    public void update(boolean emailEnabled, boolean budgetAlerts, boolean subscriptionReminders,
                       boolean billReminders, boolean groupUpdates, boolean debtReminders, Instant now) {
        this.emailEnabled = emailEnabled;
        this.budgetAlerts = budgetAlerts;
        this.subscriptionReminders = subscriptionReminders;
        this.billReminders = billReminders;
        this.groupUpdates = groupUpdates;
        this.debtReminders = debtReminders;
        this.updatedAt = now;
    }

    /** Tercih kontrolü: bu tür bildirim bu kullanıcıya üretilsin mi? */
    public boolean allows(NotificationType type) {
        if (isDeactivated()) {
            return false;
        }
        return switch (type) {
            case BUDGET_ALERT -> budgetAlerts;
            case SUBSCRIPTION -> subscriptionReminders;
            case BILL -> billReminders;
            case GROUP_EXPENSE, GROUP_INVITE, GROUP_MEMBER, SETTLEMENT -> groupUpdates;
            case DEBT_REMINDER -> debtReminders;
            case MONTHLY_SUMMARY, SYSTEM -> true; // kapatılamaz
        };
    }
}
