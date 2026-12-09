package com.cuzdan.auth.dto.response;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.UserStatus;
import java.time.Instant;

/** Kullanıcının kendi profili (GET /api/users/me) ve login yanıtındaki "user" alanı. Şifre hash'i asla yer almaz. */
public record UserResponse(
        Long id,
        String email,
        String firstName,
        String lastName,
        Role role,
        UserStatus status,
        String defaultCurrency,
        Instant lastLoginAt,
        Instant createdAt) {
}
