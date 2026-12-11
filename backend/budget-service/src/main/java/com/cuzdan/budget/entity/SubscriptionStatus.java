package com.cuzdan.budget.entity;

/**
 * Abonelik durumu. Yalnızca ACTIVE abonelikler job tarafından ücretlendirilir; PAUSED devam ettirilebilir,
 * CANCELLED son durumdur (end_date geçince job da CANCELLED yapar).
 */
public enum SubscriptionStatus {
    ACTIVE,
    PAUSED,
    CANCELLED
}
