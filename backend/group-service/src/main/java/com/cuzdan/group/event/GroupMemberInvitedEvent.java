package com.cuzdan.group.event;

/**
 * Gruba e-posta ile davet gönderildi (plan §5.2 A5, routing key: group.member.invited). notification-service
 * davet edilene bildirim üretir; {@code inviteeUserId} null ise kullanıcı henüz kayıtlı değildir (e-posta gider).
 */
public record GroupMemberInvitedEvent(Long invitationId, Long groupId, String groupName, Long inviterId,
                                      String inviteeEmail, Long inviteeUserId) {

    public static final String EVENT_TYPE = "group.member.invited";
}
