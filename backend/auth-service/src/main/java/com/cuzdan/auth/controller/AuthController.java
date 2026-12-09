package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.request.LoginRequest;
import com.cuzdan.auth.dto.request.RegisterRequest;
import com.cuzdan.auth.dto.response.LoginResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.service.AuthService;
import com.cuzdan.auth.service.LoginResult;
import com.cuzdan.auth.token.RefreshTokenCookies;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.common.security.JwtValidator;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kimlik uç noktaları. register, login ve refresh herkese açıktır
 * (application.yml → cuzdan.security.public-paths); logout giriş ister.
 */
@Tag(name = "Auth", description = "Kayıt, giriş, oturum")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    /** application.yml'daki cookie adı; ayar yoksa varsayılan. */
    private static final String REFRESH_COOKIE = "${cuzdan.auth.refresh-cookie.name:refreshToken}";
    private static final String BEARER = "Bearer ";

    private final AuthService authService;
    private final RefreshTokenCookies refreshTokenCookies;
    private final JwtValidator jwtValidator;

    @Operation(summary = "Yeni kullanıcı kaydı", description = "E-posta kayıtlıysa 409 USER_EMAIL_EXISTS")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }

    @Operation(summary = "Giriş",
            description = "Gövdede access token; refresh token HttpOnly cookie olarak döner. "
                    + "Hatalı bilgi → 401 AUTH_INVALID_CREDENTIALS, engelli → 403 USER_BANNED")
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(authService.login(request));
    }

    @Operation(summary = "Access token yenile",
            description = "Refresh token cookie'den okunur ve tek kullanımlıktır; yenisi cookie olarak döner. "
                    + "Geçersiz/kullanılmış token → 401 AUTH_REFRESH_TOKEN_INVALID")
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        return withRefreshCookie(authService.refresh(refreshToken));
    }

    @Operation(summary = "Çıkış", description = "Refresh token silinir, access token kara listeye alınır")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken) {
        // Token'ı JwtAuthenticationFilter zaten doğruladı; jti ve exp için yeniden okunur
        JwtClaims claims = jwtValidator.validate(authorization.substring(BEARER.length()).trim());
        authService.logout(claims, refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.clear().toString())
                .build();
    }

    private ResponseEntity<LoginResponse> withRefreshCookie(LoginResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.create(result.refreshToken()).toString())
                .body(result.response());
    }
}
