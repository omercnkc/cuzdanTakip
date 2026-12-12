package com.cuzdan.group.dto.response;

import com.cuzdan.group.entity.ExpenseCategory;
import com.cuzdan.group.entity.SplitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Harcama listesindeki satır: payların tamamı yerine kişi sayısı ve isteği yapanın payı (detayda paylar gelir).
 *
 * @param myShare isteği yapanın payı; harcamaya katılmıyorsa null
 */
public record GroupExpenseSummaryResponse(
        Long id,
        String description,
        BigDecimal amount,
        String currency,
        ExpenseCategory category,
        LocalDate expenseDate,
        SplitType splitType,
        Long paidByUserId,
        String paidByName,
        int participantCount,
        BigDecimal myShare,
        boolean editable,
        Instant createdAt) {
}
