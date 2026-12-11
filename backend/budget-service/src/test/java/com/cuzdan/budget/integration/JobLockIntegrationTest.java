package com.cuzdan.budget.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.budget.support.AbstractIntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.javacrumbs.shedlock.core.LockConfiguration;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.core.SimpleLock;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.config.TaskManagementConfigUtils;

/**
 * ShedLock'un gerçek Redis üzerinde çalıştığını sınar (3.7). "İki kopya" aynı Redis'i paylaşan iki iş parçacığıyla
 * taklit edilir: kilit Redis'te olduğundan, iki ayrı JVM ile aynı davranışı verir.
 */
class JobLockIntegrationTest extends AbstractIntegrationTest {

    private static final String KEY = "job-lock:budget:testJob";

    @TestConfiguration
    static class TaskConfig {
        @Bean
        LockedTask lockedTask() {
            return new LockedTask();
        }
    }

    /**
     * Gerçek job'lar (3.8) ile aynı biçim: {@code @SchedulerLock} taşıyan bir Spring bean metodu. ShedLock bean'i
     * proxy ile sardığından durum alanlarına değil, metotlara erişilir (proxy'nin kendi alanları boştur).
     */
    static class LockedTask {
        private final AtomicInteger runs = new AtomicInteger();
        private volatile CountDownLatch running = new CountDownLatch(0);
        private volatile CountDownLatch release = new CountDownLatch(0);

        public void reset(CountDownLatch running, CountDownLatch release) {
            runs.set(0);
            this.running = running;
            this.release = release;
        }

        public int runs() {
            return runs.get();
        }

        @SchedulerLock(name = "testJob", lockAtMostFor = "PT1M")
        public void run() throws InterruptedException {
            runs.incrementAndGet();
            running.countDown();
            release.await(10, TimeUnit.SECONDS);
        }

        @SchedulerLock(name = "testJobMinimum", lockAtMostFor = "PT1M", lockAtLeastFor = "PT30S")
        public void runWithMinimum() {
            runs.incrementAndGet();
        }
    }

    @Autowired
    private LockedTask task;
    @Autowired
    private LockProvider lockProvider;
    @Autowired
    private StringRedisTemplate redisTemplate;
    @Autowired
    private ApplicationContext context;

    @BeforeEach
    void reset() {
        task.reset(new CountDownLatch(0), new CountDownLatch(0));
    }

    @Test
    void kilitRedisteBeklenenAnahtarVeSureyleTutulur() {
        SimpleLock lock = lockProvider.lock(config("testJob", Duration.ofMinutes(1), Duration.ZERO)).orElseThrow();

        assertThat(redisTemplate.hasKey(KEY)).isTrue();
        assertThat(redisTemplate.getExpire(KEY, TimeUnit.SECONDS)).isBetween(50L, 60L);
        assertThat(lockProvider.lock(config("testJob", Duration.ofMinutes(1), Duration.ZERO))).isEmpty();

        lock.unlock();

        assertThat(redisTemplate.hasKey(KEY)).isFalse();
        assertThat(lockProvider.lock(config("testJob", Duration.ofMinutes(1), Duration.ZERO))).isPresent();
    }

    @Test
    void baskaKopyaKilidiTutarkenJobCalismaz() throws Exception {
        SimpleLock otherInstance = lockProvider.lock(config("testJob", Duration.ofMinutes(1), Duration.ZERO))
                .orElseThrow();

        task.run();
        assertThat(task.runs()).isEqualTo(0);

        otherInstance.unlock();
        task.run();
        assertThat(task.runs()).isEqualTo(1);
        assertThat(redisTemplate.hasKey(KEY)).isFalse();   // job bitince kilit bırakıldı
    }

    @Test
    void ayniAndaTetiklenenIkiKopyadanYalnizcaBiriCalisir() throws Exception {
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        task.reset(running, release);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> {
                task.run();
                return null;
            });
            assertThat(running.await(10, TimeUnit.SECONDS)).isTrue();   // ilk kopya job'un içinde

            Future<?> second = pool.submit(() -> {
                task.run();
                return null;
            });
            second.get(10, TimeUnit.SECONDS);   // kilidi alamadı, beklemeden döndü
            release.countDown();
            first.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        assertThat(task.runs()).isEqualTo(1);
    }

    @Test
    void lockAtLeastForKisaJobunHemenTekrarCalismasiniEngeller() {
        // Saatleri birkaç saniye kayık iki kopya: biri 00:10:00'da bitirdiyse diğeri 00:10:02'de tekrar çalıştırmasın
        task.runWithMinimum();
        task.runWithMinimum();

        assertThat(task.runs()).isEqualTo(1);
        assertThat(redisTemplate.getExpire("job-lock:budget:testJobMinimum", TimeUnit.SECONDS)).isBetween(20L, 30L);
    }

    @Test
    void testlerdeCronlarKurulmaz() {
        assertThat(context.containsBean(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME)).isFalse();
    }

    private static LockConfiguration config(String name, Duration atMost, Duration atLeast) {
        return new LockConfiguration(Instant.now(), name, atMost, atLeast);
    }
}
