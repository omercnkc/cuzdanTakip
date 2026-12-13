package com.cuzdan.common.messaging;

import com.cuzdan.common.event.EventEnvelope;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Idempotent tüketici yardımcısı (plan §11.3). RabbitMQ "en az bir kez" teslim eder: aynı olay yeniden deneme
 * ya da üretici tekrarı yüzünden iki kez gelebilir. Tüketici işini bu sınıfın içinde yapar:
 * <pre>
 * &#64;RabbitListener(queues = "budget.group-expense.queue")
 * void on(EventEnvelope&lt;GroupExpenseCreatedEvent&gt; envelope) {
 *     idempotent.process(envelope, () -&gt; mirror.create(envelope.payload()));
 * }
 * </pre>
 *
 * <p>Sıra önemlidir: önce {@code processed_events}'e INSERT, sonra iş — ikisi AYNI işlemde.
 * <ul>
 *   <li>Aynı eventId zaten varsa INSERT birincil anahtar ihlali verir → iş atlanır.</li>
 *   <li>İki kopya aynı anda gelirse ikincisinin INSERT'ü birincinin commit'ini bekler, sonra ihlal alır →
 *       "önce kontrol et, sonra ekle"deki yarış durumu oluşmaz.</li>
 *   <li>İş hata fırlatırsa işlem geri alınır, kayıt da silinir → mesaj yeniden denendiğinde iş yeniden yapılır.</li>
 * </ul>
 * Tablo her tüketici serviste şu şemayla bulunur: {@code processed_events(event_id VARCHAR(36) PK,
 * processed_at DATETIME(6))}.
 */
public class IdempotentEventProcessor {

    private static final Logger log = LoggerFactory.getLogger(IdempotentEventProcessor.class);
    private static final String INSERT_SQL = "INSERT INTO processed_events (event_id, processed_at) VALUES (?, ?)";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;

    public IdempotentEventProcessor(JdbcTemplate jdbcTemplate, TransactionTemplate transactionTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Olay daha önce işlenmediyse {@code handler}'ı çalıştırır.
     *
     * @return {@code true} iş yapıldı; {@code false} olay daha önce işlenmişti, atlandı
     */
    public boolean process(EventEnvelope<?> envelope, Runnable handler) {
        return process(envelope.eventId(), envelope.eventType(), handler);
    }

    public boolean process(UUID eventId, String eventType, Runnable handler) {
        if (eventId == null) {
            throw new IllegalArgumentException("eventId olmayan olay idempotent işlenemez: " + eventType);
        }
        Boolean done = transactionTemplate.execute(status -> {
            try {
                jdbcTemplate.update(INSERT_SQL, eventId.toString(), LocalDateTime.now(ZoneOffset.UTC));
            } catch (DuplicateKeyException e) {
                log.info("Olay daha önce işlenmiş, atlandı: {} eventId={}", eventType, eventId);
                return false;
            }
            handler.run();
            return true;
        });
        return Boolean.TRUE.equals(done);
    }
}
