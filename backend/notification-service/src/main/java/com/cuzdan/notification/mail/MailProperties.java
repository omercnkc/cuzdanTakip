package com.cuzdan.notification.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code cuzdan.mail.*}: e-posta bildirimi açık mı, gönderen adresi, e-postadaki bağlantıların frontend adresi.
 * SMTP sunucusu ayrıca {@code spring.mail.*} ile verilir.
 */
@ConfigurationProperties(prefix = "cuzdan.mail")
public record MailProperties(boolean enabled, String from, String appUrl) {
}
