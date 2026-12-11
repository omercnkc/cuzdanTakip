package com.cuzdan.budget.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /**
     * Takvim günü bu saat diliminde değişir: abonelik/fatura tarihleri ve job'lar (3.7) "bugün"ü buna göre
     * alır. UTC'de gece 00:00–03:00 arası Türkiye'de ertesi gündür.
     */
    public static final String BUSINESS_ZONE_ID = "Europe/Istanbul";
    public static final ZoneId BUSINESS_ZONE = ZoneId.of(BUSINESS_ZONE_ID);

    /** Türkiye takvimine göre bugün. */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /**
     * "Şimdi" tek kaynaktan gelir (UTC). Testlerde sabit saat verilerek soft delete zamanı ve
     * Faz 3'teki job'ların tarih hesapları kontrol edilebilir.
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
