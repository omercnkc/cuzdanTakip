package com.cuzdan.notification.service;

import com.cuzdan.notification.dto.request.PreferencesRequest;
import com.cuzdan.notification.dto.response.PreferencesResponse;
import com.cuzdan.notification.entity.NotificationPreference;
import com.cuzdan.notification.repository.NotificationPreferenceRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bildirim tercihleri (6.8). Satır normalde {@code user.registered} ile açılır; bu servisten önce kayıt olmuş
 * kullanıcının satırı yoktur: GET varsayılanları (hepsi açık) döner ama satır açmaz, PUT ilk kez açar (upsert).
 */
@Service
@RequiredArgsConstructor
public class PreferenceService {

    private final NotificationPreferenceRepository preferenceRepository;
    private final Clock clock;

    @Transactional(readOnly = true)
    public PreferencesResponse get(Long userId) {
        return PreferencesResponse.from(preferenceRepository.findById(userId)
                .orElseGet(() -> NotificationPreference.defaults(userId, clock.instant())));
    }

    @Transactional
    public PreferencesResponse update(Long userId, PreferencesRequest request) {
        Instant now = clock.instant();
        NotificationPreference preference = preferenceRepository.findById(userId)
                .orElseGet(() -> preferenceRepository.save(NotificationPreference.defaults(userId, now)));
        preference.update(request.emailEnabled(), request.budgetAlerts(), request.subscriptionReminders(),
                request.billReminders(), request.groupUpdates(), request.debtReminders(), now);
        return PreferencesResponse.from(preference);
    }
}
