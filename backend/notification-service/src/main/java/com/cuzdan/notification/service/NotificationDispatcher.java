package com.cuzdan.notification.service;

import com.cuzdan.notification.entity.Notification;
import com.cuzdan.notification.entity.NotificationPreference;
import com.cuzdan.notification.repository.NotificationPreferenceRepository;
import com.cuzdan.notification.repository.NotificationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bildirim üretiminin veritabanı tarafı (6.6): taslakları tercih kontrolünden geçirip kaydeder; kullanıcı kayıt ve
 * kapatma olaylarında tercih satırını yönetir. Olay dinleyicisi bu metotları {@code IdempotentEventProcessor}'ın
 * açtığı işlem içinde çağırır: processed_events satırı ve bildirimler birlikte yazılır ya da hiçbiri yazılmaz.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationDispatcher {

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final Clock clock;

    /**
     * Tercih kontrolü: alıcının tercih satırı yoksa varsayılanlar (hepsi açık) geçerli; hesabı kapalıysa ya da o türü
     * kapattıysa bildirim üretilmez. Tercihler tek sorguda okunur.
     *
     * @return kaydedilen bildirim sayısı
     */
    @Transactional
    public int deliver(Collection<NotificationDraft> drafts) {
        if (drafts.isEmpty()) {
            return 0;
        }
        Instant now = clock.instant();
        Map<Long, NotificationPreference> preferences = preferenceRepository
                .findAllById(drafts.stream().map(NotificationDraft::userId).distinct().toList()).stream()
                .collect(Collectors.toMap(NotificationPreference::getUserId, Function.identity()));
        List<Notification> allowed = drafts.stream()
                .filter(d -> preferences.getOrDefault(d.userId(), NotificationPreference.defaults(d.userId(), now))
                        .allows(d.type()))
                .map(d -> new Notification(d.userId(), d.type(), d.title(), d.message(), d.refType(), d.refId(), now))
                .toList();
        notificationRepository.saveAll(allowed);
        if (allowed.size() < drafts.size()) {
            log.debug("Tercih nedeniyle atlanan bildirim: {}/{}", drafts.size() - allowed.size(), drafts.size());
        }
        return allowed.size();
    }

    @Transactional
    public int deliver(NotificationDraft draft) {
        return deliver(List.of(draft));
    }

    /** A1: varsayılan tercihler (zaten varsa dokunulmaz) + hoş geldin bildirimi. */
    @Transactional
    public void userRegistered(Long userId, NotificationDraft welcome) {
        if (!preferenceRepository.existsById(userId)) {
            preferenceRepository.save(NotificationPreference.defaults(userId, clock.instant()));
        }
        deliver(welcome);
        log.info("Bildirim tercihleri açıldı: userId={}", userId);
    }

    /** A3: bundan sonra bu kullanıcıya bildirim üretilmez. Satırı yoksa (eski kullanıcı) kapalı olarak açılır. */
    @Transactional
    public void userDeactivated(Long userId) {
        Instant now = clock.instant();
        NotificationPreference preference = preferenceRepository.findById(userId)
                .orElseGet(() -> preferenceRepository.save(NotificationPreference.defaults(userId, now)));
        preference.deactivate(now);
        log.info("Kullanıcının bildirimleri durduruldu: userId={}", userId);
    }
}
