package com.cuzdan.auth.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;

class UserTest {

    @Test
    void email_isTrimmedAndLowercased() {
        assertThat(User.normalizeEmail("  Ali.Veli@Example.COM ")).isEqualTo("ali.veli@example.com");
    }

    @Test
    void email_normalizationIsLocaleIndependent() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            // Türkçe locale'de "I".toLowerCase() "ı" verirdi
            assertThat(User.normalizeEmail("ILKER@EXAMPLE.COM")).isEqualTo("ilker@example.com");
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    void create_setsDefaults() {
        User user = User.create("A@B.COM", "hash", " Ayşe ", " Yılmaz ", Role.USER);

        assertThat(user.getEmail()).isEqualTo("a@b.com");
        assertThat(user.getFirstName()).isEqualTo("Ayşe");
        assertThat(user.getLastName()).isEqualTo("Yılmaz");
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getDefaultCurrency()).isEqualTo("TRY");
    }

    @Test
    void updateProfile_trimsNames() {
        User user = User.create("a@b.com", "hash", "Ayşe", "Yılmaz", Role.USER);

        user.updateProfile("  Fatma ", " Kaya  ");

        assertThat(user.getFirstName()).isEqualTo("Fatma");
        assertThat(user.getLastName()).isEqualTo("Kaya");
    }
}
