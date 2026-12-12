package com.cuzdan.group.dto.response;

import java.math.BigDecimal;

/**
 * Bir kişinin gruptaki net bakiyesi.
 *
 * @param balance pozitif: alacaklı, negatif: borçlu
 * @param active  grubun aktif üyesi mi (ayrılmış ama bakiyesi kalmış biri false; normalde görülmez)
 */
public record MemberBalanceResponse(Long userId, String displayName, BigDecimal balance, boolean active) {
}
