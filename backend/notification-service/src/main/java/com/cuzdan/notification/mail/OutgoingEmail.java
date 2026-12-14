package com.cuzdan.notification.mail;

/**
 * Commit sonrası gönderilecek e-posta (Spring uygulama olayı, RabbitMQ'ya gitmez). Alıcı ya kayıtlı bir kullanıcıdır
 * ({@code userId}: adres S4 ile auth-service'ten alınır) ya da henüz kayıtlı olmayan bir adres ({@code address}:
 * grup daveti). İkisinden yalnızca biri dolu.
 *
 * @param body selamlama ve alt bilgi olmadan asıl metin
 */
public record OutgoingEmail(Long userId, String address, String subject, String body) {

    public static OutgoingEmail toUser(Long userId, String subject, String body) {
        return new OutgoingEmail(userId, null, subject, body);
    }

    public static OutgoingEmail toAddress(String address, String subject, String body) {
        return new OutgoingEmail(null, address, subject, body);
    }
}
