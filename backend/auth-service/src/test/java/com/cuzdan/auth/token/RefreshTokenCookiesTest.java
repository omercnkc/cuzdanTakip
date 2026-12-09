package com.cuzdan.auth.token;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.auth.config.AuthTokenProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class RefreshTokenCookiesTest {

    @Test
    void cookieIsHttpOnlySecureStrictAndScopedToAuthPath() {
        var properties = new AuthTokenProperties(null, Duration.ofDays(7), null);

        String header = new RefreshTokenCookies(properties).create("abc").toString();

        assertThat(header)
                .startsWith("refreshToken=abc")
                .contains("Path=/api/auth")
                .contains("Max-Age=604800")
                .contains("Secure")
                .contains("HttpOnly")
                .contains("SameSite=Strict");
    }

    @Test
    void clearCookie_hasSameNameAndPathWithZeroMaxAge() {
        var properties = new AuthTokenProperties(null, Duration.ofDays(7), null);

        String header = new RefreshTokenCookies(properties).clear().toString();

        // Tarayıcı ancak ad + path aynıysa eski cookie'yi siler
        assertThat(header).startsWith("refreshToken=;").contains("Path=/api/auth").contains("Max-Age=0");
    }
}
