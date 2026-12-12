package com.cuzdan.group.job;

import com.cuzdan.group.repository.GroupInvitationRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Her saat başı (plan §12): süresi geçmiş PENDING davetleri EXPIRED yapar. Olay üretmez. Tek toplu UPDATE: satır
 * başına iş (bildirim vb.) olmadığı için davetleri tek tek yüklemeye gerek yok. Kabul uçları süreyi zaten kendisi
 * kontrol eder (410); job yalnızca listeleri ve UNIQUE(group, pending_email)'i temiz tutar.
 * <p>
 * Cron'u {@link JobScheduler} tetikler: kilit Spring proxy'sinde uygulanır, aynı sınıf içinden çağrı proxy'yi
 * atlardı.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InvitationExpiryJob {

    public static final String NAME = "invitationExpiryJob";

    private final GroupInvitationRepository invitationRepository;
    private final Clock clock;

    /**
     * @return EXPIRED yapılan davet sayısı; kilit başka bir kopyadaysa ShedLock metodu çalıştırmaz ve {@code null}
     *         döner (bu yüzden dönüş tipi int değil Integer)
     */
    @SchedulerLock(name = NAME, lockAtLeastFor = "PT1M")
    @Transactional
    public Integer run() {
        long started = System.nanoTime();
        int expired = invitationRepository.expirePending(clock.instant());
        log.info("Job bitti: {} expired={} süre={}ms", NAME, expired, (System.nanoTime() - started) / 1_000_000);
        return expired;
    }
}
