package com.cuzdan.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * POST /api/admin/announcements. Üst sınırlar bildirim tablosuyla aynı (title 150, message 500): daha uzun bir metin
 * notification-service'te kırpılırdı; bunun yerine admin'e baştan söylenir.
 */
public record AnnouncementRequest(
        @NotBlank(message = "Başlık zorunludur")
        @Size(max = 150, message = "Başlık en fazla 150 karakter olabilir") String title,
        @NotBlank(message = "Mesaj zorunludur")
        @Size(max = 500, message = "Mesaj en fazla 500 karakter olabilir") String message) {
}
