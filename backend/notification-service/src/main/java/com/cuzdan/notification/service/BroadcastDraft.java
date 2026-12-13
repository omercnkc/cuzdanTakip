package com.cuzdan.notification.service;

import com.cuzdan.notification.entity.NotificationType;

/** Çok sayıda alıcıya aynı içerikle gidecek bildirim (duyuru); alıcılar ayrıca verilir. */
public record BroadcastDraft(NotificationType type, String title, String message) {
}
