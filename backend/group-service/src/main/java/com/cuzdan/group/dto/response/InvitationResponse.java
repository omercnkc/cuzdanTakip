package com.cuzdan.group.dto.response;

import com.cuzdan.group.entity.InvitationStatus;
import java.time.Instant;

/**
 * Davet. Grup sahibinin listesinde ve "davetlerim"de aynı biçim.
 *
 * @param registered davet gönderildiğinde e-posta kayıtlı bir kullanıcıya aitti
 */
public record InvitationResponse(Long id, Long groupId, String groupName, String inviterName, String inviteeEmail,
                                 boolean registered, InvitationStatus status, Instant expiresAt, Instant createdAt) {
}
