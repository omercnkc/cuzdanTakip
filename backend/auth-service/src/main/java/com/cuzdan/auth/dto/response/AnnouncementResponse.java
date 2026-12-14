package com.cuzdan.auth.dto.response;

import java.time.Instant;

/**
 * Duyuru geçmişi elemanı.
 *
 * @param createdByName duyuruyu yayınlayan admin'in adı soyadı (hesap sonradan kapansa da kayıt korunur)
 */
public record AnnouncementResponse(Long id, String title, String message, Long createdBy, String createdByName,
                                   Instant createdAt) {
}
