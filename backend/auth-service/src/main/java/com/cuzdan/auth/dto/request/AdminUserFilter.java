package com.cuzdan.auth.dto.request;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.UserStatus;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * GET /api/admin/users query parametreleri; hepsi isteğe bağlı (plan §8.1).
 *
 * @param search         e-posta, ad veya soyadında geçen metin (büyük/küçük harf duyarsız)
 * @param registeredFrom kayıt günü bu tarihten itibaren (dahil, Europe/Istanbul takvimi)
 * @param registeredTo   kayıt günü bu tarihe kadar (dahil)
 */
public record AdminUserFilter(
        String search,
        Role role,
        UserStatus status,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registeredFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate registeredTo) {
}
