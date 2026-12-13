package com.cuzdan.notification.dto.request;

import jakarta.validation.constraints.NotNull;

/**
 * PUT /api/notifications/preferences: tercihlerin tamamı gönderilir (PUT = tam değiştirme), eksik alan 400.
 * SYSTEM ve MONTHLY_SUMMARY kapatılamadığı için burada alanları yok.
 */
public record PreferencesRequest(
        @NotNull(message = "emailEnabled zorunludur") Boolean emailEnabled,
        @NotNull(message = "budgetAlerts zorunludur") Boolean budgetAlerts,
        @NotNull(message = "subscriptionReminders zorunludur") Boolean subscriptionReminders,
        @NotNull(message = "billReminders zorunludur") Boolean billReminders,
        @NotNull(message = "groupUpdates zorunludur") Boolean groupUpdates,
        @NotNull(message = "debtReminders zorunludur") Boolean debtReminders) {
}
