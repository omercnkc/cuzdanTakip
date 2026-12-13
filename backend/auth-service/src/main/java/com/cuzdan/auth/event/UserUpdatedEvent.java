package com.cuzdan.auth.event;

import com.cuzdan.common.messaging.IntegrationEvent;
/**
 * Kullanıcının profil bilgisi değişti (plan §5.2 A2, routing key: user.updated).
 * Faz 6'da group-service bununla group_members tablosundaki ad/e-posta kopyalarını günceller.
 * Olay tam güncel değerleri taşır (yalnızca değişen alanları değil): tüketici hangi alanın
 * değiştiğini bilmek zorunda kalmaz, olaylar sırasız gelse bile son hali yazar.
 */
public record UserUpdatedEvent(Long userId, String email, String firstName, String lastName)
        implements IntegrationEvent {

    public static final String EVENT_TYPE = "user.updated";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
}
