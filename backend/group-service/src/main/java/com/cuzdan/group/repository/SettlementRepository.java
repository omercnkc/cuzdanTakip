package com.cuzdan.group.repository;

import com.cuzdan.group.entity.Settlement;
import org.springframework.data.jpa.repository.JpaRepository;

/** Settlement kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface SettlementRepository extends JpaRepository<Settlement, Long> {
}
