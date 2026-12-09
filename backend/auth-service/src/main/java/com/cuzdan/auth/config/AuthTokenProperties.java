package com.cuzdan.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Token süreleri ve refresh cookie ayarları (plan §6.1).
 * <pre>
 * cuzdan.auth:
 *   access-token-ttl: 15m
 *   refresh-token-ttl: 7d
 *   refresh-cookie: { name: refreshToken, path: /api/auth, secure: true }
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.auth")
public record AuthTokenProperties(Duration accessTokenTtl, Duration refreshTokenTtl, RefreshCookie refreshCookie) {

    public AuthTokenProperties {
        accessTokenTtl = accessTokenTtl == null ? Duration.ofMinutes(15) : accessTokenTtl;
        refreshTokenTtl = refreshTokenTtl == null ? Duration.ofDays(7) : refreshTokenTtl;
        refreshCookie = refreshCookie == null ? new RefreshCookie(null, null, true) : refreshCookie;
    }

    /**
     * @param path   cookie'nin gönderileceği yol; /api/auth dışındaki isteklerde refresh token taşınmaz
     * @param secure yalnızca HTTPS (ve localhost) üzerinden gönderilir
     */
    public record RefreshCookie(String name, String path, boolean secure) {

        public RefreshCookie {
            name = name == null || name.isBlank() ? "refreshToken" : name;
            path = path == null || path.isBlank() ? "/api/auth" : path;
        }
    }
}
