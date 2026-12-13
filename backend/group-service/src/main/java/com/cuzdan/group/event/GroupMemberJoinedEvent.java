package com.cuzdan.group.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.util.List;

/**
 * Kullanıcı gruba katıldı: daveti kabul ederek ya da kodla (routing key: group.member.joined). Diğer
 * üyeler bildirim alır (plan §5.2 A6).
 *
 * @param via       INVITATION | INVITE_CODE
 * @param memberIds gruptaki diğer aktif üyeler (katılan hariç): notification-service grup üyeliğini bilmez, alıcıları buradan alır
 */
public record GroupMemberJoinedEvent(Long groupId, String groupName, Long userId, String displayName, String via,
                                     List<Long> memberIds) implements IntegrationEvent {

    public static final String EVENT_TYPE = "group.member.joined";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }
    public static final String VIA_INVITATION = "INVITATION";
    public static final String VIA_INVITE_CODE = "INVITE_CODE";
}
