package com.cuzdan.auth.controller;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.UnauthorizedException;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.common.security.JwtValidator;
import org.springframework.stereotype.Component;

/**
 * Authorization başlığındaki access token'ın jti ve exp bilgisine ihtiyaç duyan uç noktalar için
 * (logout, şifre değiştirme: token kara listeye alınır). Token'ı JwtAuthenticationFilter zaten
 * doğrulamıştır; CurrentUser bu iki alanı taşımadığı için yeniden okunur.
 */
@Component
class BearerTokenClaims {

    private static final String BEARER = "Bearer ";

    private final JwtValidator jwtValidator;

    BearerTokenClaims(JwtValidator jwtValidator) {
        this.jwtValidator = jwtValidator;
    }

    JwtClaims from(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER)) {
            throw new UnauthorizedException(CommonErrorCode.UNAUTHORIZED);
        }
        return jwtValidator.validate(authorizationHeader.substring(BEARER.length()).trim());
    }
}
