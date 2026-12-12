package com.cuzdan.group.dto.response;

import java.math.BigDecimal;
import java.util.List;

/**
 * GET /api/groups/me/summary: tüm aktif gruplarımdaki borç/alacak durumum (plan §8.3).
 * <p>
 * totalOwed ve totalReceivable grup grup toplanır, birbirinden düşülmez: bir grupta 50 borçlu, diğerinde 50
 * alacaklı olmak "ödeşmiş" demek değildir; borç ve alacak farklı kişilere, farklı gruplarda ödenir.
 *
 * @param totalOwed       borçlu olduğum grupların toplamı (pozitif sayı)
 * @param totalReceivable alacaklı olduğum grupların toplamı
 * @param net             totalReceivable − totalOwed (pozitif: genel olarak alacaklıyım)
 * @param groupCount      aktif üyesi olduğum aktif gruplar
 * @param groups          bakiyesi sıfır olmayan gruplarım, büyük tutar önce
 * @param people          kişi bazlı döküm: her grubun sadeleştirilmiş ödeme listesinde beni ilgilendirenler
 */
public record MySummaryResponse(BigDecimal totalOwed, BigDecimal totalReceivable, BigDecimal net, int groupCount,
                                List<GroupBalance> groups, List<PersonBalance> people) {

    /** @param balance pozitif: bu grupta alacaklıyım, negatif: borçluyum */
    public record GroupBalance(Long groupId, String groupName, BigDecimal balance) {
    }

    /**
     * @param amount pozitif: bana borçlu; negatif: ben ona borçluyum (gruplar toplamı)
     * @param groups gruba göre ayrıntı (ödeme her zaman grubun içinde yapılır)
     */
    public record PersonBalance(Long userId, String displayName, BigDecimal amount, List<GroupAmount> groups) {
    }

    public record GroupAmount(Long groupId, String groupName, BigDecimal amount) {
    }
}
