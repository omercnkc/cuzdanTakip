package com.cuzdan.auth.controller;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.auth.config.AuthConfig;
import com.cuzdan.auth.config.AuthTokenProperties;
import com.cuzdan.auth.dto.request.ChangePasswordRequest;
import com.cuzdan.auth.dto.response.LoginResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.dto.response.UserSummaryResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.service.AuthService;
import com.cuzdan.auth.service.InternalUserService;
import com.cuzdan.auth.service.LoginResult;
import com.cuzdan.auth.service.UserService;
import com.cuzdan.auth.token.JwtTokenProvider;
import com.cuzdan.auth.token.RefreshTokenCookies;
import com.cuzdan.common.autoconfigure.CommonJwtAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonSecurityAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonWebAutoConfiguration;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.UnauthorizedException;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.TokenRevocationChecker;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.IntStream;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Güvenlik testleri (Faz 1.9): gerçek SecurityFilterChain (common-lib), gerçek controller'lar ve
 * GlobalExceptionHandler; servisler mock. Token'lar auth-service'in kendi JwtTokenProvider'ı ile üretilir,
 * böylece üretilen token'ın filtreden geçtiği de doğrulanır.
 */
@WebMvcTest(controllers = {AuthController.class, UserController.class, InternalUserController.class},
        properties = {
                "cuzdan.security.jwt-secret=" + SecurityIntegrationTest.SECRET,
                "cuzdan.security.internal-api-key=" + SecurityIntegrationTest.INTERNAL_KEY,
                "cuzdan.security.public-paths=/api/auth/register,/api/auth/login,/api/auth/refresh",
                "eureka.client.enabled=false"
        })
@ImportAutoConfiguration({CommonJwtAutoConfiguration.class, CommonWebAutoConfiguration.class,
        CommonSecurityAutoConfiguration.class})
@Import({AuthConfig.class, RefreshTokenCookies.class, BearerTokenClaims.class})
class SecurityIntegrationTest {

    static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hs256!";
    static final String INTERNAL_KEY = "test-internal-key";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AuthService authService;
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private InternalUserService internalUserService;
    @MockitoBean
    private TokenRevocationChecker revocationChecker;

    // ---------- yardımcılar ----------

    private static JwtTokenProvider.AccessToken token(Role role, Instant issuedAt, String secret) {
        CommonSecurityProperties security = new CommonSecurityProperties();
        security.setJwtSecret(secret);
        JwtTokenProvider provider = new JwtTokenProvider(security,
                new AuthTokenProperties(Duration.ofMinutes(15), null, null), Clock.fixed(issuedAt, ZoneOffset.UTC));
        User user = User.create("ayse@example.com", "hash", "Ayşe", "Yılmaz", role);
        ReflectionTestUtils.setField(user, "id", 7L);
        return provider.generate(user);
    }

    private static String bearer(JwtTokenProvider.AccessToken token) {
        return "Bearer " + token.value();
    }

    private static JwtTokenProvider.AccessToken validUserToken() {
        return token(Role.USER, Instant.now(), SECRET);
    }

    private static UserResponse me() {
        return new UserResponse(7L, "ayse@example.com", "Ayşe", "Yılmaz", Role.USER, UserStatus.ACTIVE,
                "TRY", null, Instant.now());
    }

    // ---------- korumalı uç nokta: token kontrolleri ----------

    @Test
    void noToken_is401() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void expiredToken_is401_withExpiredCode() throws Exception {
        var expired = token(Role.USER, Instant.now().minus(Duration.ofHours(1)), SECRET);

        mvc.perform(get("/api/users/me").header("Authorization", bearer(expired)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_EXPIRED"));
        verify(userService, never()).getMe(any());
    }

    @Test
    void tokenSignedWithAnotherSecret_is401() throws Exception {
        var forged = token(Role.ADMIN, Instant.now(), "attacker-secret-that-is-also-32-bytes-long!!");

        mvc.perform(get("/api/users/me").header("Authorization", bearer(forged)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_INVALID"));
    }

    @Test
    void blacklistedToken_is401_withRevokedCode() throws Exception {
        var token = validUserToken();
        when(revocationChecker.isRevoked(token.jti())).thenReturn(true);

        mvc.perform(get("/api/users/me").header("Authorization", bearer(token)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_REVOKED"));
        verify(userService, never()).getMe(any());
    }

    @Test
    void validToken_reachesController_withUserIdFromToken() throws Exception {
        when(userService.getMe(7L)).thenReturn(me());

        mvc.perform(get("/api/users/me").header("Authorization", bearer(validUserToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void logout_withoutToken_is401() throws Exception {
        mvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized());
        verify(authService, never()).logout(any(), any());
    }

    // ---------- açık uç noktalar ----------

    @Test
    void refresh_withExpiredBearer_stillReachesController() throws Exception {
        var expired = token(Role.USER, Instant.now().minus(Duration.ofHours(1)), SECRET);
        String refreshToken = "11111111-1111-1111-1111-111111111111";
        when(authService.refresh(refreshToken)).thenReturn(
                new LoginResult(new LoginResponse("new.access", 900, me()), "22222222-2222-2222-2222-222222222222"));

        mvc.perform(post("/api/auth/refresh")
                        .header("Authorization", bearer(expired))
                        .cookie(new Cookie("refreshToken", refreshToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new.access"))
                .andExpect(header().string("Set-Cookie",
                        containsString("refreshToken=22222222-2222-2222-2222-222222222222")))
                .andExpect(header().string("Set-Cookie", containsString("HttpOnly")));
    }

    @Test
    void register_isPublic_andValidationErrorsAreListed() throws Exception {
        mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"\",\"lastName\":\"Y\",\"email\":\"bozuk\",\"password\":\"12345678\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.validationErrors.length()").value(3));
        verify(authService, never()).register(any());
    }

    @Test
    void login_wrongCredentials_returnsStandardErrorBody() throws Exception {
        when(authService.login(any())).thenThrow(new UnauthorizedException(AuthErrorCode.AUTH_INVALID_CREDENTIALS));

        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"yanlis123\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_INVALID_CREDENTIALS"))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    // ---------- /internal/** ----------

    @Test
    void internal_withoutKey_is401() throws Exception {
        mvc.perform(get("/internal/users/7"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INTERNAL_API_KEY_INVALID"));
    }

    @Test
    void internal_withUserTokenButNoKey_is401() throws Exception {
        mvc.perform(get("/internal/users/7").header("Authorization", bearer(validUserToken())))
                .andExpect(status().isUnauthorized());
        verify(internalUserService, never()).getSummary(any());
    }

    @Test
    void internal_withKey_isAllowed() throws Exception {
        when(internalUserService.getSummary(7L)).thenReturn(
                new UserSummaryResponse(7L, "Ayşe", "Yılmaz", "ayse@example.com", UserStatus.ACTIVE));

        mvc.perform(get("/internal/users/7").header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ayse@example.com"));
    }

    @Test
    void internal_batchOverLimit_is400() throws Exception {
        String ids = String.join(",", IntStream.rangeClosed(1, 101).mapToObj(String::valueOf).toList());

        mvc.perform(get("/internal/users/batch").param("ids", ids).header("X-Internal-Api-Key", INTERNAL_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verify(internalUserService, never()).getSummaries(any());
    }

    // ---------- /api/admin/** ----------

    @Test
    void adminPath_withUserRole_is403() throws Exception {
        mvc.perform(get("/api/admin/users").header("Authorization", bearer(validUserToken())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    void adminPath_withAdminRole_passesSecurity() throws Exception {
        // Admin controller'ları Faz 7'de; şimdilik güvenliği geçip 404'e düşmesi yeterli
        mvc.perform(get("/api/admin/users").header("Authorization", bearer(token(Role.ADMIN, Instant.now(), SECRET))))
                .andExpect(status().isNotFound());
    }

    @Test
    void changePassword_passesTokenClaimsToService() throws Exception {
        var token = validUserToken();
        when(userService.changePassword(any(), any())).thenReturn(
                new LoginResult(new LoginResponse("new.access", 900, me()), "33333333-3333-3333-3333-333333333333"));

        mvc.perform(put("/api/users/me/password")
                        .header("Authorization", bearer(token)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"parola99\",\"newPassword\":\"yeniParola1\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Set-Cookie", containsString("Path=/api/auth")));
        verify(userService).changePassword(argThat(claims -> claims.jti().equals(token.jti())),
                eq(new ChangePasswordRequest("parola99", "yeniParola1")));
    }

    // ---------- hesap kapatma (5.14) ----------

    @Test
    void deactivate_returns204_clearsRefreshCookie_passesTokenClaims() throws Exception {
        var token = validUserToken();

        mvc.perform(delete("/api/users/me").header("Authorization", bearer(token)))
                .andExpect(status().isNoContent())
                .andExpect(header().string("Set-Cookie", containsString("Max-Age=0")));
        verify(userService).deactivate(argThat(claims -> claims.jti().equals(token.jti()) && claims.userId() == 7L));
    }

    @Test
    void deactivate_balanceNotZero_is422_withCode() throws Exception {
        doThrow(new BusinessException(AuthErrorCode.GROUP_BALANCE_NOT_ZERO)).when(userService).deactivate(any());

        mvc.perform(delete("/api/users/me").header("Authorization", bearer(validUserToken())))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("GROUP_BALANCE_NOT_ZERO"))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void deactivate_withoutToken_is401() throws Exception {
        mvc.perform(delete("/api/users/me")).andExpect(status().isUnauthorized());
        verify(userService, never()).deactivate(any());
    }
}
