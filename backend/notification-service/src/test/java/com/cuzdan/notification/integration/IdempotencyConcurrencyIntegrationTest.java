package com.cuzdan.notification.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.messaging.IdempotentEventProcessor;
import com.cuzdan.notification.support.AbstractIntegrationTest;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 6.10: aynı olay iki kopyada <b>aynı anda</b> işlenirse (ör. servisin iki örneği, ya da onaylanmadan kopan bağlantı
 * yüzünden yeniden teslim) iş yine bir kez yapılır. Gerçek MySQL'de: birinci kopya processed_events'e yazıp işini
 * yaparken (işlem açık) ikinci kopyanın aynı birincil anahtarlı INSERT'ü satır kilidinde bekler; birinci commit
 * edince ikinci "duplicate key" alır ve işi atlar. "Önce var mı diye bak, yoksa ekle" yaklaşımında ikisi de
 * "yok" görüp işi iki kez yapardı.
 */
class IdempotencyConcurrencyIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private IdempotentEventProcessor idempotent;

    @Test
    void ayniOlayAyniAndaIkiKezGelirseIsBirKezYapilir() throws Exception {
        UUID eventId = UUID.randomUUID();
        AtomicInteger work = new AtomicInteger();
        CountDownLatch firstInside = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(() ->
                idempotent.process(eventId, "test.event", () -> {
                    work.incrementAndGet();
                    firstInside.countDown();
                    await(releaseFirst); // işlem açık, processed_events satırı kilitli
                }));
        assertThat(firstInside.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() ->
                idempotent.process(eventId, "test.event", work::incrementAndGet));

        // İkinci kopya birincinin commit'ini bekliyor: bitmemiş olmalı
        Thread.sleep(Duration.ofMillis(500));
        assertThat(second).isNotDone();

        releaseFirst.countDown();
        assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
        assertThat(second.get(10, TimeUnit.SECONDS)).isFalse(); // atlandı
        assertThat(work).hasValue(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM processed_events WHERE event_id = ?", Long.class,
                eventId.toString())).isEqualTo(1);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(10, TimeUnit.SECONDS)) {
                throw new IllegalStateException("latch zaman aşımı");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
