package com.cuzdan.auth.dto.request;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/auth/login. Şifre burada yalnızca boş olmama açısından kontrol edilir: kural kontrolü
 * (uzunluk, harf+rakam) girişte yapılırsa saldırgana şifre politikası hakkında ipucu verilmiş olur.
 */
public record LoginRequest(
        @NotBlank(message = "E-posta boş olamaz")
        String email,

        @NotBlank(message = "Şifre boş olamaz")
        String password) {

    @Override
    public String toString() {
        return "LoginRequest[email=" + email + "]";
    }
}
