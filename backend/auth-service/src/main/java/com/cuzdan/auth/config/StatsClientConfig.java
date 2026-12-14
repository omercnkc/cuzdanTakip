package com.cuzdan.auth.config;

import com.cuzdan.auth.client.BudgetStatsClient;
import com.cuzdan.auth.client.GroupStatsClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

/**
 * Admin paneli istatistik istemcileri (S6, S7). Devre kesici ve yeniden deneme bilinçli olarak yok: panel nadiren
 * açılır, devre kesicinin karar verecek kadar çağrı biriktirmesi (en az 5) pek olmaz; bir servis kapalıysa 2 sn
 * zaman aşımı ve boş alanlar (fallback) yeterli. S8'den farkı: burada yanlış karar verme riski yok, kart boş kalır.
 */
@Configuration
@EnableFeignClients(clients = {BudgetStatsClient.class, GroupStatsClient.class})
public class StatsClientConfig {
}
