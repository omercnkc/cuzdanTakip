package com.cuzdan.notification.dto.request;

import com.cuzdan.notification.entity.NotificationType;

/**
 * GET /api/notifications query parametreleri; ikisi de isteğe bağlı.
 *
 * @param isRead true: okunmuşlar, false: okunmamışlar, yok: hepsi
 * @param type   tek bir bildirim türü (geçersiz değer 400)
 */
public record NotificationFilter(Boolean isRead, NotificationType type) {
}
