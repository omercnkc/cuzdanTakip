package com.cuzdan.notification.repository;

import com.cuzdan.notification.entity.Notification;
import com.cuzdan.notification.entity.NotificationType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Sorguların hepsi user_id ile başlar: idx_notifications_user_read_created index'i kullanılır. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByUserIdOrderByIdAsc(Long userId);

    /** Filtreler null ise uygulanmaz. */
    @Query("""
            select n from Notification n
            where n.userId = :userId
              and (:isRead is null or n.read = :isRead)
              and (:type is null or n.type = :type)
            """)
    Page<Notification> search(@Param("userId") Long userId, @Param("isRead") Boolean isRead,
                              @Param("type") NotificationType type, Pageable pageable);

    /** Başkasının bildirimi bulunamamış sayılır. */
    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    long countByUserIdAndReadFalse(Long userId);

    /** Tek UPDATE; entity'ler belleğe alınmaz. clearAutomatically: aynı işlemdeki eski kopyalar okunmasın. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Notification n set n.read = true, n.readAt = :now where n.userId = :userId and n.read = false")
    int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);
}
