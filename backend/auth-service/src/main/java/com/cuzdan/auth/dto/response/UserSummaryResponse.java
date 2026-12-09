package com.cuzdan.auth.dto.response;

import com.cuzdan.auth.entity.UserStatus;

/**
 * Servisler arası kullanıcı özeti: /internal/users/{id}, /batch, /by-email (plan §5.1 S1, S2).
 * group-service bu şekle bağımlıdır; alan adı değişikliği onları da kırar.
 */
public record UserSummaryResponse(Long id, String firstName, String lastName, String email, UserStatus status) {
}
