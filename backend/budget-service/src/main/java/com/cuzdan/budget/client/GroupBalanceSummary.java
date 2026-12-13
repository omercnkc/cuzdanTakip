package com.cuzdan.budget.client;

import java.math.BigDecimal;

/**
 * group-service'ten gelen grup borç/alacak özeti (S3). Dashboard yanıtında {@code groupSummary} olarak aynen döner.
 *
 * @param totalOwed       borçlu olduğu grupların toplamı (pozitif)
 * @param totalReceivable alacaklı olduğu grupların toplamı
 * @param groupCount      aktif üyesi olduğu aktif grup sayısı
 */
public record GroupBalanceSummary(BigDecimal totalOwed, BigDecimal totalReceivable, int groupCount) {
}
