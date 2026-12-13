package com.cuzdan.common.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.common.event.EventEnvelope;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabase;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.transaction.support.TransactionTemplate;

class IdempotentEventProcessorTest {

    private EmbeddedDatabase db;
    private JdbcTemplate jdbc;
    private IdempotentEventProcessor processor;

    @BeforeEach
    void setUp() {
        db = new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2).generateUniqueName(true).build();
        jdbc = new JdbcTemplate(db);
        // Servislerin V1 migration'ıyla aynı şema
        jdbc.execute("CREATE TABLE processed_events (event_id VARCHAR(36) NOT NULL, processed_at TIMESTAMP(6) "
                + "NOT NULL, CONSTRAINT pk_processed_events PRIMARY KEY (event_id))");
        jdbc.execute("CREATE TABLE side_effects (note VARCHAR(50) NOT NULL)");
        processor = new IdempotentEventProcessor(jdbc, new TransactionTemplate(new DataSourceTransactionManager(db)));
    }

    @AfterEach
    void tearDown() {
        db.shutdown();
    }

    @Test
    void sameEventIsHandledOnlyOnce() {
        EventEnvelope<TestEvent> envelope = EventEnvelope.of(TestEvent.EVENT_TYPE, "group-service",
                new TestEvent(1L, "a"));
        AtomicInteger calls = new AtomicInteger();

        boolean first = processor.process(envelope, calls::incrementAndGet);
        boolean second = processor.process(envelope, calls::incrementAndGet);

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(calls.get()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events WHERE event_id = ?", Integer.class,
                envelope.eventId().toString())).isEqualTo(1);
    }

    @Test
    void differentEventsAreBothHandled() {
        AtomicInteger calls = new AtomicInteger();
        processor.process(UUID.randomUUID(), "t", calls::incrementAndGet);
        processor.process(UUID.randomUUID(), "t", calls::incrementAndGet);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void failedHandlerRollsBackMarkerAndWorkSoRedeliveryRetries() {
        UUID eventId = UUID.randomUUID();

        assertThatThrownBy(() -> processor.process(eventId, "t", () -> {
            jdbc.update("INSERT INTO side_effects (note) VALUES ('yarım iş')");
            throw new IllegalStateException("tüketici hatası");
        })).isInstanceOf(IllegalStateException.class);

        // Ne işaret ne de yarım iş kaldı
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM side_effects", Integer.class)).isZero();

        // Yeniden teslimde iş yapılır
        boolean retried = processor.process(eventId, "t",
                () -> jdbc.update("INSERT INTO side_effects (note) VALUES ('tam iş')"));
        assertThat(retried).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM side_effects", Integer.class)).isEqualTo(1);
    }

    @Test
    void rejectsEventWithoutId() {
        assertThatThrownBy(() -> processor.process(null, "t", () -> { }))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
