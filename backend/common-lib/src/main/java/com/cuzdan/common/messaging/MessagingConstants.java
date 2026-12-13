package com.cuzdan.common.messaging;

/** RabbitMQ topolojisinin ve mesaj başlıklarının ortak adları (plan §11.1). */
public final class MessagingConstants {

    /** Tüm olayların yayınlandığı topic exchange; routing key = eventType. */
    public static final String EVENTS_EXCHANGE = "cuzdan.events";
    /** Denemeleri tükenen mesajların düştüğü dead-letter exchange. */
    public static final String DEAD_LETTER_EXCHANGE = "cuzdan.dlx";

    /** Correlation id'nin mesajda taşındığı başlık; HTTP'deki ile aynı ad. */
    public static final String HEADER_CORRELATION_ID = "X-Correlation-Id";
    /** Olayı yayınlayan servis; zarfı açmadan log/izleme için. */
    public static final String HEADER_PRODUCER = "X-Producer";

    private MessagingConstants() {
    }
}
