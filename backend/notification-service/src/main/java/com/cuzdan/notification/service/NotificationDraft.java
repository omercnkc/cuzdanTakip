package com.cuzdan.notification.service;

import com.cuzdan.notification.entity.NotificationType;

/** Şablonun ürettiği, henüz tercih kontrolünden geçmemiş bildirim. refType/refId ya ikisi dolu ya ikisi null. */
public record NotificationDraft(Long userId, NotificationType type, String title, String message, String refType,
                                Long refId) {
}
