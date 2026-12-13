package com.cuzdan.budget.dto.response;

import com.cuzdan.budget.client.GroupBalanceSummary;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

/**
 * GET /api/dashboard/summary (plan §8.2, 4.2). Tutarlar seçilen aya, yaklaşan ödemeler ve son işlemler bugüne
 * göredir (ay seçicisi geçmiş aya gidince de "yaklaşan" bugünden bakar).
 *
 * @param budgetUsagePercent    o ayın toplam bütçesinin kullanım yüzdesi; toplam bütçe yoksa null
 * @param budgets               o ayın bütçe durumları (çubuklar): önce toplam, sonra kategori adına göre
 * @param upcomingSubscriptions önümüzdeki {@value com.cuzdan.budget.service.DashboardService#UPCOMING_DAYS} günde
 *                              yenilenecek aktif abonelikler
 * @param upcomingBills         gecikmişler ve önümüzdeki 7 günde son günü olan ödenmemiş faturalar, en acil önce
 * @param recentTransactions    son 5 işlem (aydan bağımsız); boşsa kullanıcı henüz hiç kayıt girmemiştir
 * @param groupSummary          group-service'ten (S3) grup borç/alacak özeti, aydan bağımsız; group-service'e
 *                              ulaşılamazsa null. Önbellekteki kayıtta her zaman null'dır, istekte eklenir
 */
public record DashboardSummaryResponse(YearMonth period, BigDecimal totalIncome, BigDecimal totalExpense,
                                       BigDecimal net, BigDecimal budgetUsagePercent,
                                       List<BudgetStatusResponse> budgets,
                                       List<SubscriptionResponse> upcomingSubscriptions,
                                       List<BillResponse> upcomingBills,
                                       List<TransactionResponse> recentTransactions,
                                       GroupBalanceSummary groupSummary) {

    public DashboardSummaryResponse withGroupSummary(GroupBalanceSummary summary) {
        return new DashboardSummaryResponse(period, totalIncome, totalExpense, net, budgetUsagePercent, budgets,
                upcomingSubscriptions, upcomingBills, recentTransactions, summary);
    }
}
