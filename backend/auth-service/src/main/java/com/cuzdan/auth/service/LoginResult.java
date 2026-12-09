package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.response.LoginResponse;

/**
 * Servisten controller'a dönen giriş sonucu. Refresh token gövdeye konmaz;
 * controller onu HttpOnly cookie olarak yazar.
 */
public record LoginResult(LoginResponse response, String refreshToken) {

    @Override
    public String toString() {
        return "LoginResult[userId=" + response.user().id() + "]";
    }
}
