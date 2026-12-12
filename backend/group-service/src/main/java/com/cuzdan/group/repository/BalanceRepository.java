package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupExpense;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Net bakiye sorgusu (plan §7.3: bakiye saklanmaz, hesaplanır). Bir kullanıcının bir gruptaki net bakiyesi:
 * <pre>
 *   + ödediği harcamalar       − harcamalardaki payları
 *   + gönderdiği onaylı ödemeler − aldığı onaylı ödemeler
 * </pre>
 * Pozitif: gruptan alacaklı; negatif: borçlu. Gruptaki bakiyelerin toplamı her zaman 0'dır (paylar toplamı
 * tutara eşit, her ödeme bir tarafta +, diğerinde −).
 * <p>
 * {@code Repository} (JpaRepository değil): yalnızca bu sorguyu açar, save/delete gibi metotlar gelmez.
 */
public interface BalanceRepository extends Repository<GroupExpense, Long> {

    /**
     * Dört hareket türü UNION ALL ile tek sütuna (delta) indirilir, sonra (grup, kullanıcı) başına toplanır.
     * Native SQL: JPQL'de FROM içinde alt sorgu ve UNION taşınabilir değil. Silinmiş harcamalar ve onaylanmamış
     * ödemeler bakiyeye girmez. Hiç hareketi olmayan üye sonuçta yer almaz (bakiyesi 0).
     */
    @Query(nativeQuery = true, value = """
            SELECT t.group_id AS groupId, t.user_id AS userId, SUM(t.delta) AS balance
            FROM (
                SELECT e.group_id, e.paid_by_user_id AS user_id, e.amount AS delta
                FROM group_expenses e
                WHERE e.deleted_at IS NULL AND e.group_id IN (:groupIds)
                UNION ALL
                SELECT e.group_id, s.user_id, -s.share_amount
                FROM expense_shares s JOIN group_expenses e ON e.id = s.group_expense_id
                WHERE e.deleted_at IS NULL AND e.group_id IN (:groupIds)
                UNION ALL
                SELECT st.group_id, st.from_user_id, st.amount
                FROM settlements st
                WHERE st.status = 'CONFIRMED' AND st.group_id IN (:groupIds)
                UNION ALL
                SELECT st.group_id, st.to_user_id, -st.amount
                FROM settlements st
                WHERE st.status = 'CONFIRMED' AND st.group_id IN (:groupIds)
            ) t
            GROUP BY t.group_id, t.user_id""")
    List<NetBalanceRow> netBalances(@Param("groupIds") Collection<Long> groupIds);

    interface NetBalanceRow {
        Long getGroupId();

        Long getUserId();

        BigDecimal getBalance();
    }
}
