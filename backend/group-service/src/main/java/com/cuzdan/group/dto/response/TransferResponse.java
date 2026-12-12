package com.cuzdan.group.dto.response;

import java.math.BigDecimal;

/** Sadeleştirilmiş ödeme önerisi: {@code from} kişisi {@code to} kişisine {@code amount} öder. */
public record TransferResponse(Long fromUserId, String fromName, Long toUserId, String toName, BigDecimal amount) {
}
