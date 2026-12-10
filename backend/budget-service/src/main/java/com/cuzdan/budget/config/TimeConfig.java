package com.cuzdan.budget.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /**
     * "Şimdi" tek kaynaktan gelir (UTC). Testlerde sabit saat verilerek soft delete zamanı ve
     * Faz 3'teki job'ların tarih hesapları kontrol edilebilir.
     */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
