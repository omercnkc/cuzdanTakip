package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.Subscription;
import org.springframework.data.jpa.repository.JpaRepository;

/** Faz 3.1: yalnızca temel CRUD. Abonelik sorguları (CRUD 3.3, ücretlendirme job'u 3.8) ilgili adımlarda eklenir. */
public interface SubscriptionRepository extends JpaRepository<Subscription, Long> {
}
