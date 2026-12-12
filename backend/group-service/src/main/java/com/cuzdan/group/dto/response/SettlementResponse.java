package com.cuzdan.group.dto.response;

import com.cuzdan.group.entity.SettlementStatus;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Borç kapatma kaydı.
 *
 * @param canRespond isteği yapan bu ödemeyi onaylayıp reddedebilir mi (alacaklı ve PENDING); frontend
 *                   Onayla/Reddet butonlarını buna göre gösterir, asıl kontrol sunucuda
 */
public record SettlementResponse(
        Long id,
        Long fromUserId,
        String fromName,
        Long toUserId,
        String toName,
        BigDecimal amount,
        String note,
        SettlementStatus status,
        Instant createdAt,
        Instant confirmedAt,
        boolean canRespond) {
}
