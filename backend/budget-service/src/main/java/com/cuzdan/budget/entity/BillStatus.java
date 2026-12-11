package com.cuzdan.budget.entity;

/** Fatura durumu. PENDING → (son ödeme tarihi geçince BillOverdueJob) OVERDUE; ikisi de ödenince PAID. */
public enum BillStatus {
    PENDING,
    PAID,
    OVERDUE
}
