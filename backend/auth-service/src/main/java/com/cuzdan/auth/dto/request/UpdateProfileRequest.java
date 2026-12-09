package com.cuzdan.auth.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PUT /api/users/me. E-posta değişikliği MVP'de yok (diğer servislerdeki kopyalar ve davet eşleşmesi etkilenir). */
public record UpdateProfileRequest(
        @NotBlank(message = "Ad boş olamaz")
        @Size(max = 50, message = "Ad en fazla 50 karakter olabilir")
        String firstName,

        @NotBlank(message = "Soyad boş olamaz")
        @Size(max = 50, message = "Soyad en fazla 50 karakter olabilir")
        String lastName) {
}
