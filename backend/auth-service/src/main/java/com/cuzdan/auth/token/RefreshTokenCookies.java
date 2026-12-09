package com.cuzdan.auth.token;

import com.cuzdan.auth.config.AuthTokenProperties;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Refresh token cookie'si. HttpOnly: JavaScript okuyamaz (XSS ile çalınamaz).
 * SameSite=Strict: başka siteden gelen isteklere eklenmez (CSRF). Path: yalnızca /api/auth isteklerine gider.
 */
@Component
public class RefreshTokenCookies {

    private final AuthTokenProperties properties;

    public RefreshTokenCookies(AuthTokenProperties properties) {
        this.properties = properties;
    }

    public String name() {
        return properties.refreshCookie().name();
    }

    public ResponseCookie create(String refreshToken) {
        return build(refreshToken, properties.refreshTokenTtl());
    }

    /** Logout: aynı ad ve path ile Max-Age=0 gönderilir; tarayıcı cookie'yi siler. */
    public ResponseCookie clear() {
        return build("", Duration.ZERO);
    }

    private ResponseCookie build(String value, Duration maxAge) {
        AuthTokenProperties.RefreshCookie settings = properties.refreshCookie();
        return ResponseCookie.from(settings.name(), value)
                .httpOnly(true)
                .secure(settings.secure())
                .sameSite("Strict")
                .path(settings.path())
                .maxAge(maxAge)
                .build();
    }
}
