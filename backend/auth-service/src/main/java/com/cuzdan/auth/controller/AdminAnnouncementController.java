package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.request.AnnouncementRequest;
import com.cuzdan.auth.dto.response.AnnouncementResponse;
import com.cuzdan.auth.service.AnnouncementService;
import com.cuzdan.common.security.CurrentUser;
import com.cuzdan.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Admin duyuruları (Faz 7.3). Yetki: gateway admin-paths + servis güvenlik zinciri + @PreAuthorize. */
@Tag(name = "Admin – Duyurular", description = "Tüm aktif kullanıcılara sistem bildirimi")
@RestController
@RequestMapping("/api/admin/announcements")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class AdminAnnouncementController {

    private final AnnouncementService announcementService;

    @Operation(summary = "Duyuru geçmişi", description = "En yeni önce (sort yok sayılır). Sayfalama: page, size.")
    @GetMapping
    public PageResponse<AnnouncementResponse> list(@ParameterObject Pageable pageable) {
        return announcementService.list(pageable);
    }

    @Operation(summary = "Duyuru yayınla",
            description = "Kaydedilir ve admin.announcement.created yayınlanır; notification-service tüm aktif "
                    + "kullanıcılara SYSTEM bildirimi oluşturur. Başlık en fazla 150, mesaj en fazla 500 karakter.")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AnnouncementResponse create(@AuthenticationPrincipal CurrentUser admin,
                                       @Valid @RequestBody AnnouncementRequest request) {
        return announcementService.create(admin.id(), request);
    }
}
