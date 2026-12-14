package com.cuzdan.auth.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * group-service istatistik ucu (plan §5.1 S7). Aynı servise giden {@link GroupBalanceClient}'tan ayrı bir Feign
 * istemcisi: contextId farklı olmalı, yoksa iki arayüz aynı bean adıyla çakışır. Zaman aşımı
 * spring.cloud.openfeign.client.config.group-stats altında.
 */
@FeignClient(name = "group-service", contextId = "group-stats", path = "/internal")
public interface GroupStatsClient {

    @GetMapping("/stats")
    GroupStats stats();

    record GroupStats(Long totalGroups, Long activeGroups, Long totalGroupExpenses) {

        public static final GroupStats UNAVAILABLE = new GroupStats(null, null, null);
    }
}
