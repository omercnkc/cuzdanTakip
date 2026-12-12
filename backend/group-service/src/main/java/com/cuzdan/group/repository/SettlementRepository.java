package com.cuzdan.group.repository;

import com.cuzdan.group.entity.Settlement;
import com.cuzdan.group.entity.SettlementStatus;
import org.springframework.data.jpa.repository.JpaRepository;

/** Settlement kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    /** Arşivlemeden önce: onay bekleyen ödeme kalmamalı. */
    boolean existsByGroupIdAndStatus(Long groupId, SettlementStatus status);
}
