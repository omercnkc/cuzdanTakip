package com.cuzdan.group.event;

/**
 * Kullanıcı gruba katıldı: daveti kabul ederek ya da kodla (routing key: group.member.joined). Grup sahibi
 * bildirim alır.
 *
 * @param via INVITATION | INVITE_CODE
 */
public record GroupMemberJoinedEvent(Long groupId, String groupName, Long userId, String displayName, String via) {

    public static final String EVENT_TYPE = "group.member.joined";
    public static final String VIA_INVITATION = "INVITATION";
    public static final String VIA_INVITE_CODE = "INVITE_CODE";
}
