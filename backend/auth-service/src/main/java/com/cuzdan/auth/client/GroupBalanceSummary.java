package com.cuzdan.auth.client;

import java.math.BigDecimal;

/**
 * group-service'ten gelen grup borç/alacak özeti (S8).
 *
 * @param totalOwed       borçlu olduğu grupların toplamı (pozitif)
 * @param totalReceivable alacaklı olduğu grupların toplamı
 * @param groupCount      aktif üyesi olduğu aktif grup sayısı
 */
public record GroupBalanceSummary(BigDecimal totalOwed, BigDecimal totalReceivable, int groupCount) {

    /** Borç da alacak da sıfır mı? signum ölçeğe bakmaz: 0.00 ve 0 ikisi de sıfırdır */
    public boolean isSettled() {
        return totalOwed.signum() == 0 && totalReceivable.signum() == 0;
    }
}
