package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.dto.request.LoginRequest;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapperImpl;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.token.AuthTokenIssuer;
import com.cuzdan.auth.token.JwtTokenProvider;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.auth.token.TokenBlacklistService;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceLoginTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

    private final UserRepository repository = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final JwtTokenProvider tokenProvider = mock(JwtTokenProvider.class);
    private final RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
    private final LoginAttemptService loginAttempts = mock(LoginAttemptService.class);
    private final AuthService service = new AuthService(repository, encoder, new UserMapperImpl(),
            mock(ApplicationEventPublisher.class),
            new AuthTokenIssuer(tokenProvider, refreshTokenService, new UserMapperImpl()), refreshTokenService,
            loginAttempts,
            mock(TokenBlacklistService.class), Clock.fixed(NOW, ZoneOffset.UTC));

    private final User user = existingUser(UserStatus.ACTIVE);

    private User existingUser(UserStatus status) {
        User u = User.create("ayse@example.com", encoder.encode("parola99"), "Ayşe", "Yılmaz", Role.USER);
        ReflectionTestUtils.setField(u, "id", 7L);
        u.setStatus(status);
        when(repository.findByEmail("ayse@example.com")).thenReturn(Optional.of(u));
        return u;
    }

    private void givenTokens() {
        when(tokenProvider.generate(any())).thenReturn(
                new JwtTokenProvider.AccessToken("access.jwt", "jti-1", NOW.plusSeconds(900)));
        when(tokenProvider.ttlSeconds()).thenReturn(900L);
        when(refreshTokenService.create(7L)).thenReturn("refresh-uuid");
    }

    private static ErrorCode errorCodeOf(Throwable ex) {
        return ((BaseException) ex).getErrorCode();
    }

    @Test
    void login_success_returnsTokensAndUpdatesLastLogin() {
        givenTokens();

        LoginResult result = service.login(new LoginRequest(" AYSE@example.com ", "parola99"));

        assertThat(result.response().accessToken()).isEqualTo("access.jwt");
        assertThat(result.response().expiresIn()).isEqualTo(900L);
        assertThat(result.response().user().id()).isEqualTo(7L);
        assertThat(result.refreshToken()).isEqualTo("refresh-uuid");
        assertThat(user.getLastLoginAt()).isEqualTo(NOW);
    }

    @Test
    void login_wrongPassword_isInvalidCredentials() {
        assertThatThrownBy(() -> service.login(new LoginRequest("ayse@example.com", "yanlis123")))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_INVALID_CREDENTIALS));
        assertThat(user.getLastLoginAt()).isNull();
        verify(refreshTokenService, never()).create(any());
    }

    @Test
    void login_unknownEmail_isSameErrorAsWrongPassword() {
        when(repository.findByEmail("yok@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("yok@example.com", "parola99")))
                .satisfies(ex -> {
                    assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_INVALID_CREDENTIALS);
                    assertThat(errorCodeOf(ex).httpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
                });
    }

    @Test
    void login_bannedUser_isRejected() {
        existingUser(UserStatus.BANNED);

        assertThatThrownBy(() -> service.login(new LoginRequest("ayse@example.com", "parola99")))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.USER_BANNED));
        verify(tokenProvider, never()).generate(any());
    }

    @Test
    void login_bannedUserWithWrongPassword_doesNotRevealBan() {
        existingUser(UserStatus.BANNED);

        assertThatThrownBy(() -> service.login(new LoginRequest("ayse@example.com", "yanlis123")))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_INVALID_CREDENTIALS));
    }

    @Test
    void login_wrongPassword_recordsFailure_andSuccessResets() {
        givenTokens();

        assertThatThrownBy(() -> service.login(new LoginRequest("ayse@example.com", "yanlis123")));
        verify(loginAttempts).recordFailure("ayse@example.com");
        verify(loginAttempts, never()).reset(any());

        service.login(new LoginRequest("AYSE@example.com", "parola99"));
        verify(loginAttempts).reset("ayse@example.com");
    }

    @Test
    void login_unknownEmail_alsoRecordsFailure() {
        when(repository.findByEmail("yok@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("yok@example.com", "parola99")));

        verify(loginAttempts).recordFailure("yok@example.com");
    }

    @Test
    void login_whenLocked_rejectsWithoutCheckingPassword() {
        doThrow(new BaseException(AuthErrorCode.AUTH_ACCOUNT_LOCKED, 12L))
                .when(loginAttempts).checkNotLocked("ayse@example.com");

        // Doğru şifreyle bile kilitli: yoksa 401/423 farkı doğru şifreyi ele verirdi
        assertThatThrownBy(() -> service.login(new LoginRequest("ayse@example.com", "parola99")))
                .satisfies(ex -> {
                    assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_ACCOUNT_LOCKED);
                    assertThat(errorCodeOf(ex).httpStatus()).isEqualTo(HttpStatus.LOCKED);
                    assertThat(ex).hasMessageContaining("12 dakika");
                });
        verify(repository, never()).findByEmail(any());
        verify(loginAttempts, never()).reset(any());
        verify(loginAttempts, never()).recordFailure(any());
    }

    @Test
    void login_passiveUser_isRejected() {
        existingUser(UserStatus.PASSIVE);

        assertThatThrownBy(() -> service.login(new LoginRequest("ayse@example.com", "parola99")))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.USER_DEACTIVATED));
        verify(refreshTokenService, never()).create(any());
    }
}
