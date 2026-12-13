package com.cuzdan.notification.repository;

import com.cuzdan.notification.entity.NotificationPreference;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, Long> {

    /** Hesabı kapatılmış kullanıcılar: duyuru dağıtımında alıcı listesinden çıkarılır. */
    @Query("select p.userId from NotificationPreference p where p.deactivatedAt is not null")
    Set<Long> findDeactivatedUserIds();
}
