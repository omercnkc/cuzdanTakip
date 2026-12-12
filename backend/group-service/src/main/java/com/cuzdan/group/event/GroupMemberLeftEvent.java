package com.cuzdan.group.event;

/**
 * Üye gruptan ayrıldı ya da çıkarıldı (plan §5.2 A6, routing key: group.member.left). Kalan üyeler bilgilendirilir;
 * çıkarılan kişi de bildirim alır.
 *
 * @param removedBy çıkaran OWNER; kendi isteğiyle ayrıldıysa null
 * @param reason    LEFT | REMOVED
 */
public record GroupMemberLeftEvent(Long groupId, String groupName, Long userId, String displayName, Long removedBy,
                                   String reason) {

    public static final String EVENT_TYPE = "group.member.left";
    public static final String REASON_LEFT = "LEFT";
    public static final String REASON_REMOVED = "REMOVED";
}
