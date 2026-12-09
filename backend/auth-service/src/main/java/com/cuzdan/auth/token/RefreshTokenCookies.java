package com.cuzdan.auth.token;

import com.cuzdan.auth.config.AuthTokenProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Refresh token cookie'si. HttpOnly: JavaScript okuyamaz (XSS ile çalınamaz).
 * SameSite=Strict: başka siteden gelen isteklere eklenmez (CSRF). Path: yalnızca /api/auth isteklerine gider.
 */
@Component
public class RefreshTokenCookies {

    private final AuthTokenProperties.RefreshCookie settings;
    private final AuthTokenProperties properties;

    public RefreshTokenCookies(AuthTokenProperties properties) {
        this.properties = properties;
        this.settings = properties.refreshCookie();
    }

    public ResponseCookie create(String refreshToken) {
        return ResponseCookie.from(settings.name(), refreshToken)
                .httpOnly(true)
                .secure(settings.secure())
                .sameSite("Strict")
                .path(settings.path())
                .maxAge(properties.refreshTokenTtl())
                .build();
    }
}
