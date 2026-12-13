package com.cuzdan.notification.controller;

import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.common.web.PageResponse;
import com.cuzdan.notification.dto.request.NotificationFilter;
import com.cuzdan.notification.dto.request.PreferencesRequest;
import com.cuzdan.notification.dto.response.NotificationResponse;
import com.cuzdan.notification.dto.response.PreferencesResponse;
import com.cuzdan.notification.dto.response.ReadAllResponse;
import com.cuzdan.notification.dto.response.UnreadCountResponse;
import com.cuzdan.notification.service.NotificationService;
import com.cuzdan.notification.service.PreferenceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Bildirim API'si (plan §8.4). Kimlik token'dan gelir; başkasının bildirimine erişim 404 döner. */
@Tag(name = "Bildirimler", description = "Bildirim listesi, okunmamış sayısı, okundu işaretleme, tercihler")
@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final PreferenceService preferenceService;

    @Operation(summary = "Bildirimlerim",
            description = "isRead (true/false) ve type isteğe bağlı. En yeni önce sıralanır (sort yok sayılır). "
                    + "Sayfalama: page, size (varsayılan 20, en fazla 100).")
    @GetMapping
    public PageResponse<NotificationResponse> list(@AuthenticationPrincipal CurrentUser currentUser,
                                                   @ParameterObject NotificationFilter filter,
                                                   @ParameterObject Pageable pageable) {
        return notificationService.list(currentUser.id(), filter, pageable);
    }

    @Operation(summary = "Okunmamış bildirim sayısı",
            description = "Zil ikonu için; Redis'te 5 dk cache'lenir, yeni bildirim ve okundu işaretlemede yenilenir.")
    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount(@AuthenticationPrincipal CurrentUser currentUser) {
        return notificationService.unreadCount(currentUser.id());
    }

    @Operation(summary = "Okundu işaretle", description = "Zaten okunmuşsa değişmez (ilk okunma zamanı korunur).")
    @PatchMapping("/{id}/read")
    public NotificationResponse markRead(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        return notificationService.markRead(currentUser.id(), id);
    }

    @Operation(summary = "Tümünü okundu yap", description = "Okundu yapılan bildirim sayısını döner.")
    @PatchMapping("/read-all")
    public ReadAllResponse markAllRead(@AuthenticationPrincipal CurrentUser currentUser) {
        return notificationService.markAllRead(currentUser.id());
    }

    @Operation(summary = "Bildirimi sil")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        notificationService.delete(currentUser.id(), id);
    }

    @Operation(summary = "Bildirim tercihlerim",
            description = "Hiç kaydedilmemişse varsayılanlar (hepsi açık). Sistem duyuruları ve aylık özet kapatılamaz.")
    @GetMapping("/preferences")
    public PreferencesResponse getPreferences(@AuthenticationPrincipal CurrentUser currentUser) {
        return preferenceService.get(currentUser.id());
    }

    @Operation(summary = "Bildirim tercihlerini güncelle", description = "Altı alanın hepsi zorunlu (tam değiştirme).")
    @PutMapping("/preferences")
    public PreferencesResponse updatePreferences(@AuthenticationPrincipal CurrentUser currentUser,
                                                 @Valid @RequestBody PreferencesRequest request) {
        return preferenceService.update(currentUser.id(), request);
    }
}
