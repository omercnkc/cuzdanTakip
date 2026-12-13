package com.cuzdan.notification.entity;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Tercih kontrolü: hangi tür hangi bayrağa bağlı, kapatılamayanlar, hesap kapatma. */
class NotificationPreferenceTest {

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

    @Test
    void varsayilandaHerSeyAcik() {
        NotificationPreference p = NotificationPreference.defaults(1L, NOW);
        for (NotificationType type : NotificationType.values()) {
            assertThat(p.allows(type)).as(type.name()).isTrue();
        }
        assertThat(p.isEmailEnabled()).isTrue();
    }

    @Test
    void grupBayragiDortTuruBirlikteKapatir_ozetVeSistemKapatilamaz() {
        NotificationPreference p = NotificationPreference.defaults(1L, NOW);
        ReflectionTestUtils.setField(p, "groupUpdates", false);
        ReflectionTestUtils.setField(p, "budgetAlerts", false);

        assertThat(p.allows(NotificationType.GROUP_EXPENSE)).isFalse();
        assertThat(p.allows(NotificationType.GROUP_INVITE)).isFalse();
        assertThat(p.allows(NotificationType.GROUP_MEMBER)).isFalse();
        assertThat(p.allows(NotificationType.SETTLEMENT)).isFalse();
        assertThat(p.allows(NotificationType.BUDGET_ALERT)).isFalse();
        assertThat(p.allows(NotificationType.DEBT_REMINDER)).isTrue(); // ayrı bayrak
        assertThat(p.allows(NotificationType.MONTHLY_SUMMARY)).isTrue();
        assertThat(p.allows(NotificationType.SYSTEM)).isTrue();
    }

    @Test
    void hesapKapaninHicbirTurUretilmez_ilkKapatmaZamaniKorunur() {
        NotificationPreference p = NotificationPreference.defaults(1L, NOW);
        p.deactivate(NOW);
        p.deactivate(NOW.plusSeconds(60));

        assertThat(p.getDeactivatedAt()).isEqualTo(NOW);
        for (NotificationType type : NotificationType.values()) {
            assertThat(p.allows(type)).as(type.name()).isFalse();
        }
    }
}
