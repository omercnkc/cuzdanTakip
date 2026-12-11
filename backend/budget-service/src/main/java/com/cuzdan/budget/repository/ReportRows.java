package com.cuzdan.budget.repository;

import com.cuzdan.budget.entity.PaymentMethod;
import com.cuzdan.budget.entity.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;

/** Rapor sorgularının JPQL projeksiyonları (ReportRepository). */
public final class ReportRows {

    private ReportRows() {
    }

    public interface CategoryTotal {
        Long getCategoryId();

        String getName();

        String getColor();

        BigDecimal getTotal();
    }

    public interface MonthTotal {
        Integer getYear();

        Integer getMonth();

        TransactionType getType();

        BigDecimal getTotal();
    }

    public interface DayTotal {
        LocalDate getDay();

        BigDecimal getTotal();
    }

    public interface MethodTotal {
        /** null: ödeme yöntemi girilmemiş kayıtlar. */
        PaymentMethod getMethod();

        BigDecimal getTotal();
    }
}
