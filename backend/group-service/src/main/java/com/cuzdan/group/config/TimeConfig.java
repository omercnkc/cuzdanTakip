package com.cuzdan.group.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TimeConfig {

    /** "Şimdi" tek kaynaktan gelir (UTC); testlerde sabit saat verilebilir (katılma, davet yanıt anı). */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
