package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Budget;
import org.springframework.data.jpa.repository.JpaRepository;

/** Faz 3.1: yalnızca temel CRUD. Bütçe sorguları (CRUD 3.5, eşik kontrolü 3.6) ilgili adımlarda eklenir. */
public interface BudgetRepository extends JpaRepository<Budget, Long> {
}
