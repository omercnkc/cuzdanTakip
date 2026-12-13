package com.cuzdan.notification.dto.response;

import com.cuzdan.notification.entity.Notification;
import com.cuzdan.notification.entity.NotificationType;
import java.time.Instant;

/** Bildirim listesi elemanı. refType/refId doluysa frontend tıklanınca ilgili sayfaya gider (ör. GROUP / 7). */
public record NotificationResponse(Long id, NotificationType type, String title, String message, String refType,
                                   Long refId, boolean isRead, Instant readAt, Instant createdAt) {

    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getMessage(), n.getRefType(),
                n.getRefId(), n.isRead(), n.getReadAt(), n.getCreatedAt());
    }
}
