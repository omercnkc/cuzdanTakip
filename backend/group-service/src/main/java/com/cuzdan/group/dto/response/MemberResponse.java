package com.cuzdan.group.dto.response;

import com.cuzdan.group.entity.MemberRole;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Grup üyesi ve gruptaki net bakiyesi.
 *
 * @param balance pozitif: gruptan alacaklı; negatif: borçlu
 */
public record MemberResponse(Long userId, String displayName, String email, MemberRole role, Instant joinedAt,
                             BigDecimal balance) {
}
