package com.cuzdan.group.event;

import java.math.BigDecimal;

/** Harcama olaylarında bir kişinin payı: budget-service bunu kişisel gider olarak yazar (plan §5.2 A7). */
public record ExpenseShareItem(Long userId, BigDecimal amount) {
}
