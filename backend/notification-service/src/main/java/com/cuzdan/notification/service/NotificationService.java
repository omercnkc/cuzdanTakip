package com.cuzdan.notification.service;

import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.web.PageResponse;
import com.cuzdan.notification.dto.request.NotificationFilter;
import com.cuzdan.notification.dto.response.NotificationResponse;
import com.cuzdan.notification.dto.response.ReadAllResponse;
import com.cuzdan.notification.dto.response.UnreadCountResponse;
import com.cuzdan.notification.entity.Notification;
import com.cuzdan.notification.exception.NotificationErrorCode;
import com.cuzdan.notification.repository.NotificationRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcının kendi bildirimleri (6.8). Her işlem token'daki kullanıcıyla sınırlıdır: başkasının bildirimi
 * 404 NOTIFICATION_NOT_FOUND döner (403 dönülseydi o id'nin var olduğu sızardı).
 */
@Service
@RequiredArgsConstructor
public class NotificationService {

    /** Liste her zaman en yeni önce; eşit zamanlılar id ile sabit sırada (sayfalar arası kayma olmaz). */
    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final NotificationRepository notificationRepository;
    private final UnreadCountCache unreadCountCache;
    private final Clock clock;

    /** İstemcinin sort parametresi yok sayılır: bildirim listesinde anlamlı tek sıra zaman sırasıdır. */
    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long userId, NotificationFilter filter, Pageable pageable) {
        Pageable page = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), NEWEST_FIRST);
        return PageResponse.of(notificationRepository.search(userId, filter.isRead(), filter.type(), page),
                NotificationResponse::from);
    }

    /** Önce Redis; yoksa COUNT sorgusu ve sonuç 5 dk cache'lenir. */
    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(Long userId) {
        Long cached = unreadCountCache.get(userId);
        if (cached != null) {
            return new UnreadCountResponse(cached);
        }
        long count = notificationRepository.countByUserIdAndReadFalse(userId);
        unreadCountCache.put(userId, count);
        return new UnreadCountResponse(count);
    }

    @Transactional
    public NotificationResponse markRead(Long userId, Long id) {
        Notification notification = findOwned(userId, id);
        if (!notification.isRead()) {
            notification.markRead(clock.instant());
            unreadCountCache.evictAfterCommit(userId);
        }
        return NotificationResponse.from(notification);
    }

    @Transactional
    public ReadAllResponse markAllRead(Long userId) {
        int updated = notificationRepository.markAllRead(userId, clock.instant());
        if (updated > 0) {
            unreadCountCache.evictAfterCommit(userId);
        }
        return new ReadAllResponse(updated);
    }

    @Transactional
    public void delete(Long userId, Long id) {
        Notification notification = findOwned(userId, id);
        notificationRepository.delete(notification);
        if (!notification.isRead()) {
            unreadCountCache.evictAfterCommit(userId);
        }
    }

    private Notification findOwned(Long userId, Long id) {
        return notificationRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new BaseException(NotificationErrorCode.NOTIFICATION_NOT_FOUND));
    }
}
