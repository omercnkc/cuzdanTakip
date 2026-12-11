package com.cuzdan.budget.controller;

import com.cuzdan.budget.dto.request.SubscriptionRequest;
import com.cuzdan.budget.dto.request.SubscriptionStatusRequest;
import com.cuzdan.budget.dto.response.SubscriptionListResponse;
import com.cuzdan.budget.dto.response.SubscriptionResponse;
import com.cuzdan.budget.entity.SubscriptionStatus;
import com.cuzdan.budget.service.SubscriptionService;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Düzenli abonelikler. Kimlik token'dan gelir; başkasının aboneliğine erişim 404 döner. */
@Tag(name = "Abonelikler", description = "Düzenli ödemeler (Netflix, Spotify, spor salonu...)")
@RestController
@RequestMapping("/api/subscriptions")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionService subscriptionService;

    @Operation(summary = "Abonelik listesi",
            description = "Sayfalama yok (kişi başı birkaç düzine kayıt). status verilirse liste daraltılır. "
                    + "monthlyTotal / yearlyTotal her zaman ACTIVE aboneliklerin aylığa / yıla normalize toplamıdır.")
    @GetMapping
    public SubscriptionListResponse list(@AuthenticationPrincipal CurrentUser currentUser,
                                         @RequestParam(required = false) SubscriptionStatus status) {
        return subscriptionService.list(currentUser.id(), status);
    }

    @Operation(summary = "Yaklaşan yenilemeler",
            description = "Bugünden itibaren days gün içinde (1–365, varsayılan 30) yenilenecek aktif abonelikler, "
                    + "en yakın önce. Her abonelik için yalnızca sıradaki ödeme.")
    @GetMapping("/upcoming")
    public List<SubscriptionResponse> upcoming(@AuthenticationPrincipal CurrentUser currentUser,
                                               @RequestParam(defaultValue = "30")
                                               @Min(value = 1, message = "Gün sayısı en az 1 olmalı")
                                               @Max(value = SubscriptionService.MAX_UPCOMING_DAYS,
                                                       message = "Gün sayısı en fazla 365 olabilir") int days) {
        return subscriptionService.upcoming(currentUser.id(), days);
    }

    @Operation(summary = "Abonelik detayı")
    @GetMapping("/{id}")
    public SubscriptionResponse get(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        return subscriptionService.get(currentUser.id(), id);
    }

    @Operation(summary = "Abonelik ekle",
            description = "ACTIVE başlar. Kategori GİDER tipinde ve aktif olmalı (422). İlk ödeme: başlangıç tarihi "
                    + "gelecekteyse o gün, geçmişteyse bugün ya da sonraki dönem günü (geçmiş dönemler gider yazılmaz).")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SubscriptionResponse create(@AuthenticationPrincipal CurrentUser currentUser,
                                       @Valid @RequestBody SubscriptionRequest request) {
        return subscriptionService.create(currentUser.id(), request);
    }

    @Operation(summary = "Abonelik güncelle",
            description = "İptal edilmiş abonelik güncellenemez (409 SUBSCRIPTION_CANCELLED). Periyot ya da başlangıç "
                    + "tarihi değişirse sonraki ödeme tarihi yeniden hesaplanır.")
    @PutMapping("/{id}")
    public SubscriptionResponse update(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                       @Valid @RequestBody SubscriptionRequest request) {
        return subscriptionService.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Durum değiştir (durdur / devam / iptal)",
            description = "ACTIVE ⇄ PAUSED, ikisinden de CANCELLED. CANCELLED son durumdur (409). Devam ettirilince "
                    + "durdurulduğu sürede kaçan dönemler ücretlendirilmez; bitiş tarihi geçmişse 422 SUBSCRIPTION_ENDED.")
    @PatchMapping("/{id}/status")
    public SubscriptionResponse changeStatus(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id,
                                             @Valid @RequestBody SubscriptionStatusRequest request) {
        return subscriptionService.changeStatus(currentUser.id(), id, request.status());
    }

    @Operation(summary = "Abonelik sil", description = "Oluşmuş giderler kalır.")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser currentUser, @PathVariable Long id) {
        subscriptionService.delete(currentUser.id(), id);
    }
}
