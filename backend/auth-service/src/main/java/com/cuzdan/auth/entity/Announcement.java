package com.cuzdan.auth.entity;

import com.cuzdan.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Admin duyurusu (plan §7.1 announcements, Faz 7.3). Geçmiş kaydı olarak saklanır; tüm aktif kullanıcılara dağıtımı
 * notification-service yapar ({@code admin.announcement.created}). Oluşturulduktan sonra değiştirilmez: bildirimler
 * dağıtılmış olur, düzenleme kullanıcıların gördüğüyle kaydı ayrıştırırdı.
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "announcements")
public class Announcement extends BaseEntity {

    @Column(nullable = false, length = 150, updatable = false)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String message;

    @Column(name = "created_by", nullable = false, updatable = false)
    private Long createdBy;

    public static Announcement create(String title, String message, Long createdBy) {
        Announcement announcement = new Announcement();
        announcement.title = title.strip();
        announcement.message = message.strip();
        announcement.createdBy = createdBy;
        return announcement;
    }
}
