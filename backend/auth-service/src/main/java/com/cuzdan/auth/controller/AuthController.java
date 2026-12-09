package com.cuzdan.auth.controller;

import com.cuzdan.auth.dto.request.RegisterRequest;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Herkese açık kimlik uç noktaları (application.yml → cuzdan.security.public-paths). */
@Tag(name = "Auth", description = "Kayıt, giriş, oturum")
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "Yeni kullanıcı kaydı", description = "E-posta kayıtlıysa 409 USER_EMAIL_EXISTS")
    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return authService.register(request);
    }
}
