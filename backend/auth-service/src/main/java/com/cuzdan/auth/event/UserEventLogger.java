package com.cuzdan.auth.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Faz 6'ya kadar olayların gerçekten (ve yalnızca commit sonrası) yayınlandığını log'da görmek için.
 * AFTER_COMMIT varsayılan fazdır: kayıt rollback olursa bu metot hiç çağrılmaz.
 * Faz 6'daki RabbitMQ adaptörü aynı mekanizmayla dinleyecek.
 */
@Slf4j
@Component
public class UserEventLogger {

    @TransactionalEventListener
    public void onUserRegistered(UserRegisteredEvent event) {
        log.info("Olay yayınlandı: {} userId={}", UserRegisteredEvent.EVENT_TYPE, event.userId());
    }

    @TransactionalEventListener
    public void onUserUpdated(UserUpdatedEvent event) {
        log.info("Olay yayınlandı: {} userId={}", UserUpdatedEvent.EVENT_TYPE, event.userId());
    }

    @TransactionalEventListener
    public void onUserDeactivated(UserDeactivatedEvent event) {
        log.info("Olay yayınlandı: {} userId={}", UserDeactivatedEvent.EVENT_TYPE, event.userId());
    }
}
