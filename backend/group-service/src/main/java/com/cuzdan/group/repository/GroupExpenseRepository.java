package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupExpense;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** GroupExpense kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupExpenseRepository extends JpaRepository<GroupExpense, Long> {

    /** Harcama yalnızca URL'deki gruba aitse ve silinmemişse bulunur (GroupAccessService.requireExpenseEditor). */
    Optional<GroupExpense> findByIdAndGroupIdAndDeletedAtIsNull(Long id, Long groupId);
}
