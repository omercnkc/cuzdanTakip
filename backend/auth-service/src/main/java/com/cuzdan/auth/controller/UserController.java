package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.request.ChangePasswordRequest;
import com.cuzdan.auth.dto.request.UpdateProfileRequest;
import com.cuzdan.auth.dto.response.LoginResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.service.LoginResult;
import com.cuzdan.auth.service.UserService;
import com.cuzdan.auth.token.RefreshTokenCookies;
import com.cuzdan.common.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Giriş yapmış kullanıcının kendi profili. Kimlik token'dan gelir; URL'de id yoktur. */
@Tag(name = "Profil", description = "Giriş yapmış kullanıcının kendi hesabı")
@RestController
@RequestMapping("/api/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final RefreshTokenCookies refreshTokenCookies;
    private final BearerTokenClaims bearerTokenClaims;

    @Operation(summary = "Profilim")
    @GetMapping
    public UserResponse getMe(@AuthenticationPrincipal CurrentUser currentUser) {
        return userService.getMe(currentUser.id());
    }

    @Operation(summary = "Profil güncelle", description = "Ad/soyad değiştiyse user.updated olayı yayınlanır")
    @PutMapping
    public UserResponse updateMe(@AuthenticationPrincipal CurrentUser currentUser,
                                 @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateProfile(currentUser.id(), request);
    }

    @Operation(summary = "Şifre değiştir",
            description = "Diğer tüm oturumlar kapanır; bu cihaz için yeni token çifti döner. "
                    + "Mevcut şifre yanlış → 400 CURRENT_PASSWORD_INVALID")
    @PutMapping("/password")
    public ResponseEntity<LoginResponse> changePassword(
            @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            @Valid @RequestBody ChangePasswordRequest request) {
        LoginResult result = userService.changePassword(bearerTokenClaims.from(authorization), request);
        // Cookie'nin Path'i /api/auth; farklı bir yoldan gelen yanıt da onu set edebilir
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshTokenCookies.create(result.refreshToken()).toString())
                .body(result.response());
    }
}
