package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Bill;
import org.springframework.data.jpa.repository.JpaRepository;

/** Faz 3.1: yalnızca temel CRUD. Fatura sorguları (CRUD/ödeme 3.4, gecikme job'u 3.8) ilgili adımlarda eklenir. */
public interface BillRepository extends JpaRepository<Bill, Long> {
}
