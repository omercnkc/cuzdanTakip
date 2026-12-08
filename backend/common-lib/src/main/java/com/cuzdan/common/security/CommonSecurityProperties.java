package com.cuzdan.common.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml:
 * <pre>
 * cuzdan:
 *   security:
 *     jwt-secret: ${JWT_SECRET}
 *     internal-api-key: ${INTERNAL_API_KEY}
 *     public-paths: [ /api/auth/login ]   # varsayılanlara EK olarak
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.security")
public class CommonSecurityProperties {

    /** Her yerde herkese açık olan yollar (Ant deseni). */
    public static final List<String> DEFAULT_PUBLIC_PATHS = List.of(
            "/actuator/health/**", "/actuator/info",
            "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html",
            "/api/*/ping", "/api/*/ping/**",
            "/error");

    private String jwtSecret;
    private String internalApiKey;
    private List<String> publicPaths = new ArrayList<>();

    /** Varsayılanlar + servise özel yollar. */
    public List<String> allPublicPaths() {
        List<String> all = new ArrayList<>(DEFAULT_PUBLIC_PATHS);
        all.addAll(publicPaths);
        return all;
    }

    public String getJwtSecret() {
        return jwtSecret;
    }

    public void setJwtSecret(String jwtSecret) {
        this.jwtSecret = jwtSecret;
    }

    public String getInternalApiKey() {
        return internalApiKey;
    }

    public void setInternalApiKey(String internalApiKey) {
        this.internalApiKey = internalApiKey;
    }

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths;
    }
}
