package com.cuzdan.group.dto.response;

import com.cuzdan.group.entity.GroupStatus;
import com.cuzdan.group.entity.MemberRole;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Grup kartı ve detay. Rol ve bakiye isteği yapan kullanıcıya göredir.
 *
 * @param myBalance  pozitif: gruptan alacaklıyım; negatif: borçluyum
 * @param inviteCode yalnızca OWNER'a dolu gelir, MEMBER için null (plan §13.1: davet kararı sahibindir)
 */
public record GroupResponse(Long id, String name, String description, GroupStatus status, String currency,
                            Long ownerId, MemberRole myRole, long memberCount, BigDecimal myBalance,
                            String inviteCode, Instant createdAt) {
}
