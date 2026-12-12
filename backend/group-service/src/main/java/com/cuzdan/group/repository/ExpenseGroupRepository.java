package com.cuzdan.group.repository;

import com.cuzdan.group.entity.ExpenseGroup;
import com.cuzdan.group.entity.GroupStatus;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** ExpenseGroup kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface ExpenseGroupRepository extends JpaRepository<ExpenseGroup, Long> {
    /** Kod ile katılma (5.5). */
    Optional<ExpenseGroup> findByInviteCode(String inviteCode);

    boolean existsByInviteCode(String inviteCode);

    /** Admin istatistiği (5.11). */
    long countByStatus(GroupStatus status);
}
