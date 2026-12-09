package com.cuzdan.auth.config;

import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties({AuthTokenProperties.class, LoginAttemptProperties.class})
public class AuthConfig {

    /** "Şimdi" tek kaynaktan gelir; testlerde sabit bir saat verilerek token süreleri kontrol edilebilir. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
