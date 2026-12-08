package com.cuzdan.gateway.filter;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Gateway'e özel güvenlik ayarları.
 * <pre>
 * cuzdan.gateway:
 *   public-paths: [ /api/auth/login, /api/auth/register, /api/auth/refresh ]   # Faz 1
 *   admin-paths:  [ /api/admin/** ]
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.gateway")
public class GatewaySecurityProperties {

    private List<String> publicPaths = new ArrayList<>();
    private List<String> adminPaths = new ArrayList<>(List.of("/api/admin/**"));

    public List<String> getPublicPaths() {
        return publicPaths;
    }

    public void setPublicPaths(List<String> publicPaths) {
        this.publicPaths = publicPaths;
    }

    public List<String> getAdminPaths() {
        return adminPaths;
    }

    public void setAdminPaths(List<String> adminPaths) {
        this.adminPaths = adminPaths;
    }
}
