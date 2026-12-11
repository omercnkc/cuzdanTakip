package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.SubscriptionStatus;
import jakarta.validation.constraints.NotNull;

/** PATCH /api/subscriptions/{id}/status: ACTIVE (devam), PAUSED (durdur), CANCELLED (iptal). */
public record SubscriptionStatusRequest(
        @NotNull(message = "Durum seçilmeli")
        SubscriptionStatus status) {
}
