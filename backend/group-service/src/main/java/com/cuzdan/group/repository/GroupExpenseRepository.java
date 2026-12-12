package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupExpense;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * GroupExpense kalıcılığı. {@link JpaSpecificationExecutor}: filtreli liste için {@code findAll(spec, pageable)}
 * (filtreler GroupExpenseSpecifications'ta).
 */
public interface GroupExpenseRepository extends JpaRepository<GroupExpense, Long>, JpaSpecificationExecutor<GroupExpense> {

    /** Harcama yalnızca URL'deki gruba aitse ve silinmemişse bulunur (GroupAccessService.requireExpenseEditor). */
    Optional<GroupExpense> findByIdAndGroupIdAndDeletedAtIsNull(Long id, Long groupId);

    /** Admin istatistiği (5.11): silinmemiş harcama sayısı. */
    long countByDeletedAtIsNull();

    /**
     * Listedeki sayfanın paylarını tek sorguda getirir (kişi sayısı ve "benim payım" için). Sayfadaki her harcama
     * için {@code getShares()} çağırmak N+1 sorgu olurdu: 20 satırlık sayfa = 21 sorgu.
     */
    @Query("""
            select s.expense.id as expenseId, s.userId as userId, s.shareAmount as amount
            from ExpenseShare s where s.expense.id in :expenseIds""")
    List<ShareRow> findShareRows(@Param("expenseIds") Collection<Long> expenseIds);

    /** Arayüz projeksiyonu: yalnızca gereken üç kolon okunur, entity oluşturulmaz. */
    interface ShareRow {
        Long getExpenseId();

        Long getUserId();

        BigDecimal getAmount();
    }
}
