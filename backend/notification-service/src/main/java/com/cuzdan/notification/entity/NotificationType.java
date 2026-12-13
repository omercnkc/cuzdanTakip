package com.cuzdan.notification.entity;

/**
 * Bildirim türü (plan §7.4). Her tür bir tercih bayrağına bağlıdır ({@link NotificationPreference#allows}); {@code SYSTEM}
 * (hoş geldin, duyuru) ve {@code MONTHLY_SUMMARY} kapatılamaz. {@code GROUP_MEMBER} plana eklendi: katılma / ayrılma.
 */
public enum NotificationType {
    BUDGET_ALERT,
    SUBSCRIPTION,
    BILL,
    GROUP_EXPENSE,
    GROUP_INVITE,
    GROUP_MEMBER,
    SETTLEMENT,
    DEBT_REMINDER,
    MONTHLY_SUMMARY,
    SYSTEM
}
