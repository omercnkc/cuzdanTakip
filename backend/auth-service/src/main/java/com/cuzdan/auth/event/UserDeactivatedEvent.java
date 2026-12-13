package com.cuzdan.auth.event;

/**
 * Kullanıcı hesabını kapattı (plan §5.2 A3, routing key: user.deactivated). Faz 6'da group-service üyeliklerini
 * USER_PASSIVE yapar (OWNER ise sahipliği devreder), notification-service bildirim üretmeyi durdurur.
 */
public record UserDeactivatedEvent(Long userId) {

    public static final String EVENT_TYPE = "user.deactivated";
}
