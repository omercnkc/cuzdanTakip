package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.util.List;

/**
 * Üye gruptan ayrıldı ya da çıkarıldı (plan §5.2 A6, routing key: group.member.left). Kalan üyeler bilgilendirilir;
 * çıkarılan kişi de bildirim alır.
 *
 * @param removedBy çıkaran OWNER; kendi isteğiyle ayrıldıysa null
 * @param reason    LEFT | REMOVED
 * @param memberIds gruptaki diğer aktif üyeler (ayrılan hariç): notification-service grup üyeliğini bilmez, alıcıları buradan alır
 */
public record GroupMemberLeftEvent(Long groupId, String groupName, Long userId, String displayName, Long removedBy,
                                   String reason, List<Long> memberIds) implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.member.left";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
    public static final String REASON_LEFT = "LEFT";
    public static final String REASON_REMOVED = "REMOVED";
}
