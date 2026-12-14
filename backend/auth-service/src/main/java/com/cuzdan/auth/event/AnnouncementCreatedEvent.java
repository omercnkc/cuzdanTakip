package com.cuzdan.auth.event;

import com.cuzdan.common.messaging.IntegrationEvent;

/**
 * Admin duyuru yayınladı (plan §5.2 A4, routing key: admin.announcement.created). Commit sonrası RabbitMQ'ya gider;
 * notification-service alıcıları S5 ile auth-service'ten alır ve herkese SYSTEM bildirimi üretir (6.7). Alan adları
 * notification-service'teki IncomingEvents.AnnouncementCreated ile aynı olmalı.
 */
public record AnnouncementCreatedEvent(Long announcementId, String title, String message) implements IntegrationEvent {

    public static final String EVENT_TYPE = "admin.announcement.created";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
