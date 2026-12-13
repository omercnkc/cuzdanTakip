package com.cuzdan.budget.event;

import com.cuzdan.common.messaging.IntegrationEvent;
import java.math.BigDecimal;
import java.time.YearMonth;

/**
 * Geçen ayın özeti hazır (plan §5.2 A17, routing key: monthly.summary.ready). Ayın 1'i 08:00'de geçen ay işlemi
 * ya da bütçesi olan her kullanıcı için bir kez. Bildirim: "Kasım özetin: 30.000 ₺ gelir, 5.450 ₺ gider.
 * En çok Kira'ya harcadın (%92). 1 bütçe aşıldı."
 *
 * @param topCategory en çok harcanan gider kategorisi; o ay gideri yoksa null
 * @param budgets     o ayın bütçe özeti; bütçesi yoksa null
 */
public record MonthlySummaryReadyEvent(Long userId, YearMonth period, BigDecimal totalIncome, BigDecimal totalExpense,
                                       BigDecimal net, int transactionCount, TopCategory topCategory,
                                       BudgetSummary budgets) implements IntegrationEvent {

    public static final String EVENT_TYPE = "monthly.summary.ready";

    @Override
    public String eventType() {
        return EVENT_TYPE;
    }

    /** @param sharePercent bu kategorinin toplam giderdeki payı, bir ondalık */
    public record TopCategory(Long categoryId, String name, BigDecimal amount, BigDecimal sharePercent) {
    }

    /**
     * @param count               bütçe sayısı (toplam + kategori)
     * @param exceeded            limiti aşılanlar
     * @param totalBudgetPercent  toplam bütçenin kullanım yüzdesi; toplam bütçe yoksa null
     */
    public record BudgetSummary(int count, int exceeded, BigDecimal totalBudgetPercent) {
    }
}
