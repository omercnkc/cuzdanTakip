package com.cuzdan.budget.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** PUT /api/categories/{id}. Tip bilerek yok: değişirse bağlı işlemlerin tip uyumu bozulurdu. */
public record CategoryUpdateRequest(
        @NotBlank(message = "Kategori adı boş olamaz")
        @Size(max = CategoryRules.NAME_MAX, message = "Kategori adı en fazla 50 karakter olabilir")
        String name,

        @NotBlank(message = "İkon seçilmeli")
        @Size(max = CategoryRules.ICON_MAX, message = "İkon adı en fazla 50 karakter olabilir")
        @Pattern(regexp = CategoryRules.ICON_PATTERN, message = "Geçersiz ikon")
        String icon,

        @NotBlank(message = "Renk seçilmeli")
        @Pattern(regexp = CategoryRules.COLOR_PATTERN, message = "Renk #RRGGBB biçiminde olmalı")
        String color) {
}
