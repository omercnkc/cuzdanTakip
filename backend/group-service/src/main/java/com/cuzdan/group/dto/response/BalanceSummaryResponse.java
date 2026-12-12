package com.cuzdan.group.dto.response;

import java.math.BigDecimal;

/**
 * GET /internal/groups/users/{userId}/balance-summary (plan §5.1 S3 ve S8). budget-service dashboard kartını
 * doldurur; auth-service hesap kapatmadan önce ikisinin de 0 olduğunu doğrular. Her zaman DB'den hesaplanır.
 *
 * @param totalOwed       borçlu olduğu grupların toplamı (pozitif)
 * @param totalReceivable alacaklı olduğu grupların toplamı
 * @param groupCount      aktif üyesi olduğu aktif gruplar
 */
public record BalanceSummaryResponse(BigDecimal totalOwed, BigDecimal totalReceivable, int groupCount) {
}
