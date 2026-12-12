package com.cuzdan.group.repository;

import com.cuzdan.group.entity.Settlement;
import com.cuzdan.group.entity.SettlementStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Settlement kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    /** Arşivlemeden önce: onay bekleyen ödeme kalmamalı. */
    boolean existsByGroupIdAndStatus(Long groupId, SettlementStatus status);

    /** Üye ayrılmadan / çıkarılmadan önce: borçlu ya da alacaklı olduğu onay bekleyen ödeme var mı? */
    @Query("""
            select count(s) > 0 from Settlement s
            where s.group.id = :groupId and s.status = com.cuzdan.group.entity.SettlementStatus.PENDING
              and (s.fromUserId = :userId or s.toUserId = :userId)""")
    boolean existsPendingInvolving(@Param("groupId") Long groupId, @Param("userId") Long userId);
}
