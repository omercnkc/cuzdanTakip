package com.cuzdan.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Brute force koruması (plan §6.1): {@code window} içinde {@code maxAttempts} hatalı giriş →
 * {@code lockDuration} boyunca kilit.
 * <pre>
 * cuzdan.auth.login-attempts:
 *   max-attempts: 5
 *   window: 15m
 *   lock-duration: 15m
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.auth.login-attempts")
public record LoginAttemptProperties(Integer maxAttempts, Duration window, Duration lockDuration) {

    public LoginAttemptProperties {
        maxAttempts = maxAttempts == null ? 5 : maxAttempts;
        window = window == null ? Duration.ofMinutes(15) : window;
        lockDuration = lockDuration == null ? Duration.ofMinutes(15) : lockDuration;
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("cuzdan.auth.login-attempts.max-attempts en az 1 olmalı");
        }
    }
}
