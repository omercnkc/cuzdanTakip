package com.cuzdan.auth.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * budget-service istatistik ucu (plan §5.1 S6). Zaman aşımı application.yml'de
 * (spring.cloud.openfeign.client.config.budget-service). Hata durumunda boş değerler
 * {@link com.cuzdan.auth.service.AdminDashboardService}'te verilir.
 */
@FeignClient(name = "budget-service", path = "/internal")
public interface BudgetStatsClient {

    @GetMapping("/stats")
    BudgetStats stats();

    /** @param monthlyVolume bu ay tarihli kayıt sayısı (tutar değil) */
    record BudgetStats(Long totalTransactions, Long totalSubscriptions, Long monthlyVolume) {

        public static final BudgetStats UNAVAILABLE = new BudgetStats(null, null, null);
    }
}
