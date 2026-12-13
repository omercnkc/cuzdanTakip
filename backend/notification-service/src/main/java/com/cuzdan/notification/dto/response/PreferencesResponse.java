package com.cuzdan.notification.dto.response;

import com.cuzdan.notification.entity.NotificationPreference;

/** Kullanıcının bildirim tercihleri; satırı yoksa varsayılanlar (hepsi açık). */
public record PreferencesResponse(boolean emailEnabled, boolean budgetAlerts, boolean subscriptionReminders,
                                  boolean billReminders, boolean groupUpdates, boolean debtReminders) {

    public static PreferencesResponse from(NotificationPreference p) {
        return new PreferencesResponse(p.isEmailEnabled(), p.isBudgetAlerts(), p.isSubscriptionReminders(),
                p.isBillReminders(), p.isGroupUpdates(), p.isDebtReminders());
    }
}
