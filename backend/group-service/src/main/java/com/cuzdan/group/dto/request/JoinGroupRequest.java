package com.cuzdan.group.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/groups/join. Büyük/küçük harf ve kenar boşlukları serviste normalize edilir. */
public record JoinGroupRequest(
        @NotBlank(message = "Davet kodu boş olamaz")
        @Size(max = 20, message = "Davet kodu geçersiz")
        String inviteCode) {
}
