package com.cuzdan.auth.event;

/**
 * Yeni kullanıcı kaydoldu (plan §5.2 A1, routing key: user.registered).
 * Faz 1–5'te Spring ApplicationEvent olarak yayınlanır; Faz 6'da bir adaptör bunu EventEnvelope'a
 * sarıp RabbitMQ'ya gönderir (notification-service: hoş geldin bildirimi + varsayılan tercihler).
 * Şifre veya hash gibi hassas alanlar olaya asla konmaz.
 */
public record UserRegisteredEvent(Long userId, String email, String firstName, String lastName) {

    public static final String EVENT_TYPE = "user.registered";
}
