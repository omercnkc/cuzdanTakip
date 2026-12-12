package com.cuzdan.group.repository;

import com.cuzdan.group.entity.GroupExpense;
import org.springframework.data.jpa.repository.JpaRepository;

/** GroupExpense kalıcılığı; sorgular ilgili alt görevlerde eklenir. */
public interface GroupExpenseRepository extends JpaRepository<GroupExpense, Long> {
}
