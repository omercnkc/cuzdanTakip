package com.cuzdan.budget.entity;

/**
 * Gelir mi gider mi. Hem kategorinin hem işlemin tipidir: bir işlem yalnızca aynı tipteki
 * kategoriye bağlanabilir (Faz 2.4). Adları DB'deki CHECK kısıtıyla aynıdır.
 */
public enum TransactionType {
    INCOME,
    EXPENSE
}
