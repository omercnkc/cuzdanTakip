package com.cuzdan.group.config;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /**
     * Takvim günü/ayı bu saat diliminde değişir (budget-service ile aynı). Raporlardaki "bu ay" buna göre alınır:
     * UTC'de 1 Ocak 01:00, Türkiye'de zaten 1 Ocak 04:00'tür ama 31 Aralık 22:00 UTC, Türkiye'de 1 Ocak'tır.
     */
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Istanbul");

    /** Türkiye takvimine göre bugün. */
    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(BUSINESS_ZONE));
    }

    /** "Şimdi" tek kaynaktan gelir (UTC); testlerde sabit saat verilebilir (katılma, davet yanıt anı). */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
