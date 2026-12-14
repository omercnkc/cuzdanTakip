package com.cuzdan.common.security;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * .env.example'daki örnek sırlar ("change_me...") herkese açık repoda durur. JWT_SECRET örnek değerinde kalırsa
 * onu bilen herkes geçerli bir ADMIN token'ı imzalayabilir; INTERNAL_API_KEY ile /internal/** açılır.
 * Örnek değer yerel geliştirmede bilerek kullanılabildiği için açılış engellenmez, ama her açılışta görünür bir
 * uyarı loglanır (8.6). Değerin kendisi asla loglanmaz.
 */
public final class PlaceholderSecrets {

    private static final Logger log = LoggerFactory.getLogger(PlaceholderSecrets.class);

    private PlaceholderSecrets() {
    }

    /** Değer .env.example'daki gibi bir yer tutucu mu? */
    public static boolean isPlaceholder(String value) {
        return value != null && value.toLowerCase(Locale.ROOT).contains("change_me");
    }

    /** Yer tutucuysa uyarır; uyarı verildiyse true. */
    public static boolean warnIfPlaceholder(String envName, String value) {
        if (!isPlaceholder(value)) {
            return false;
        }
        log.warn("GÜVENLİK: {} hâlâ .env.example'daki örnek değerde. Yerel geliştirme dışında mutlaka değiştirin "
                + "(ör. openssl rand -base64 48).", envName);
        return true;
    }
}
