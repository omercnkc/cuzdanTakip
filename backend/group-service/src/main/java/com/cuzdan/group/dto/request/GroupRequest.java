package com.cuzdan.group.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/groups ve PUT /api/groups/{id}. */
public record GroupRequest(
        @NotBlank(message = "Grup adı boş olamaz")
        @Size(max = 100, message = "Grup adı en fazla 100 karakter olabilir")
        String name,

        @Size(max = 255, message = "Açıklama en fazla 255 karakter olabilir")
        String description) {
}
