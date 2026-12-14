package com.cuzdan.notification.service;

import com.cuzdan.notification.entity.Notification;
import com.cuzdan.notification.entity.NotificationType;
import com.cuzdan.notification.mail.OutgoingEmail;
import com.cuzdan.notification.entity.NotificationPreference;
import com.cuzdan.notification.repository.NotificationPreferenceRepository;
import com.cuzdan.notification.repository.NotificationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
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

    /**
     * E-posta olarak da gönderilen türler (6.11): kişiyi doğrudan ilgilendiren, kaçırılmaması gerekenler. Grup
     * harcaması / üyelik / ödeme bildirimleri sık ve gürültülü olduğu için yalnızca uygulama içinde kalır; duyurular
     * (SYSTEM) binlerce alıcıya tek tek S4 çağrısı gerektireceği için e-postayla gönderilmez.
     */
    static final Set<NotificationType> EMAIL_TYPES = EnumSet.of(NotificationType.GROUP_INVITE,
            NotificationType.BUDGET_ALERT, NotificationType.BILL, NotificationType.SUBSCRIPTION,
            NotificationType.DEBT_REMINDER, NotificationType.MONTHLY_SUMMARY);

    /** Duyuru dağıtımında tek JDBC batch'indeki satır sayısı. */
    static final int BROADCAST_BATCH_SIZE = 500;
    private static final String BROADCAST_INSERT = "INSERT INTO notifications "
            + "(user_id, type, title, message, ref_type, ref_id, is_read, read_at, created_at) "
            + "VALUES (?, ?, ?, ?, NULL, NULL, FALSE, NULL, ?)";

    private final NotificationRepository notificationRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final JdbcTemplate jdbcTemplate;
    private final UnreadCountCache unreadCountCache;
    private final ApplicationEventPublisher events;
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
        List<NotificationDraft> allowedDrafts = drafts.stream()
                .filter(d -> preference(preferences, d.userId(), now).allows(d.type()))
                .toList();
        List<Notification> allowed = allowedDrafts.stream()
                .map(d -> new Notification(d.userId(), d.type(), d.title(), d.message(), d.refType(), d.refId(), now))
                .toList();
        notificationRepository.saveAll(allowed);
        // E-posta: türü uygunsa ve kullanıcı e-postayı kapatmadıysa. Commit sonrası gönderilir (EmailNotifier)
        allowedDrafts.stream()
                .filter(d -> EMAIL_TYPES.contains(d.type()) && preference(preferences, d.userId(), now).isEmailEnabled())
                .forEach(d -> events.publishEvent(OutgoingEmail.toUser(d.userId(), d.title(), d.message())));
        unreadCountCache.evictAfterCommit(allowed.stream().map(Notification::getUserId).toList());
        if (allowed.size() < drafts.size()) {
            log.debug("Tercih nedeniyle atlanan bildirim: {}/{}", drafts.size() - allowed.size(), drafts.size());
        }
        return allowed.size();
    }

    @Transactional
    public int deliver(NotificationDraft draft) {
        return deliver(List.of(draft));
    }

    /** Kullanıcıya bağlı olmayan e-posta (kayıtsız adrese grup daveti); null ise bir şey yapılmaz. */
    public void email(OutgoingEmail email) {
        if (email != null) {
            events.publishEvent(email);
        }
    }

    private static NotificationPreference preference(Map<Long, NotificationPreference> preferences, Long userId,
                                                     Instant now) {
        NotificationPreference p = preferences.get(userId);
        return p != null ? p : NotificationPreference.defaults(userId, now);
    }

    /**
     * A4: aynı bildirimi verilen bütün kullanıcılara toplu ekler. Binlerce satır olabileceği için JPA yerine
     * JdbcTemplate batch'i kullanılır: IDENTITY anahtarlı entity'lerde Hibernate her satırı ayrı INSERT ile yazar,
     * burada {@value #BROADCAST_BATCH_SIZE}'lük gruplar halinde gönderilir. Hepsi çağıranın (idempotent tüketicinin)
     * işleminde: dağıtım ya tamamen yazılır ya hiç.
     * <p>
     * Tercih kontrolü: SYSTEM kapatılamaz; yalnızca hesabı kapatılmış kullanıcılar çıkarılır (tek sorgu).
     *
     * @return kaydedilen bildirim sayısı
     */
    @Transactional
    public int broadcast(BroadcastDraft draft, Collection<Long> userIds) {
        Set<Long> deactivated = preferenceRepository.findDeactivatedUserIds();
        List<Long> recipients = userIds.stream().filter(Objects::nonNull).distinct()
                .filter(id -> !deactivated.contains(id)).toList();
        if (recipients.isEmpty()) {
            return 0;
        }
        // UTC duvar saati olarak yazılır (Hibernate'in jdbc.time_zone=UTC ile yazdığı gibi); Timestamp kullanılsaydı
        // sürücü JVM saat dilimine göre kaydırırdı
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        jdbcTemplate.batchUpdate(BROADCAST_INSERT, recipients, BROADCAST_BATCH_SIZE, (ps, userId) -> {
            ps.setLong(1, userId);
            ps.setString(2, draft.type().name());
            ps.setString(3, draft.title());
            ps.setString(4, draft.message());
            ps.setObject(5, now);
        });
        unreadCountCache.evictAfterCommit(recipients);
        return recipients.size();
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
