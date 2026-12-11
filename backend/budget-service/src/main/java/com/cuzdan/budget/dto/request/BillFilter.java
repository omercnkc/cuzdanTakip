package com.cuzdan.budget.dto.request;

import com.cuzdan.budget.entity.BillStatus;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * GET /api/bills query parametreleri; hepsi isteğe bağlı. Tarih aralığı son ödeme tarihine (dueDate)
 * uygulanır, iki uç da dahildir. Başlangıç ≤ bitiş ve en fazla 2 yıl kuralı serviste denetlenir.
 */
public record BillFilter(
        BillStatus status,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate startDate,

        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
        LocalDate endDate) {
}
