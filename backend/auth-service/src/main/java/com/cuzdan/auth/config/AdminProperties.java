package com.cuzdan.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * İlk admin hesabı (.env: ADMIN_EMAIL, ADMIN_PASSWORD).
 * <pre>
 * cuzdan.admin:
 *   email: ${ADMIN_EMAIL:}
 *   password: ${ADMIN_PASSWORD:}
 * </pre>
 */
@ConfigurationProperties(prefix = "cuzdan.admin")
public record AdminProperties(String email, String password, String firstName, String lastName) {

    public AdminProperties {
        firstName = firstName == null || firstName.isBlank() ? "Sistem" : firstName;
        lastName = lastName == null || lastName.isBlank() ? "Yöneticisi" : lastName;
    }

    public boolean isConfigured() {
        return email != null && !email.isBlank() && password != null && !password.isBlank();
    }
}
