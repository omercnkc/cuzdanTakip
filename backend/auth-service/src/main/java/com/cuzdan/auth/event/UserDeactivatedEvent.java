package com.cuzdan.auth.event;

import com.cuzdan.common.messaging.IntegrationEvent;
/**
 * Kullanıcı hesabını kapattı (plan §5.2 A3, routing key: user.deactivated). Faz 6'da group-service üyeliklerini
 * USER_PASSIVE yapar (OWNER ise sahipliği devreder), notification-service bildirim üretmeyi durdurur.
 */
public record UserDeactivatedEvent(Long userId) implements IntegrationEvent {

    public static final String EVENT_TYPE = "user.deactivated";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
