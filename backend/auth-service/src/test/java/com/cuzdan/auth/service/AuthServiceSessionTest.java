package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.cuzdan.common.security.JwtClaims;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/** Refresh token rotasyonu ve logout (Faz 1.6). */
class AuthServiceSessionTest {

    private static final String OLD_REFRESH = "11111111-1111-1111-1111-111111111111";

    private final UserRepository repository = mock(UserRepository.class);
    private final JwtTokenProvider tokenProvider = mock(JwtTokenProvider.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final TokenBlacklistService blacklist = mock(TokenBlacklistService.class);
    private final AuthService service = new AuthService(repository, new BCryptPasswordEncoder(4),
            new UserMapperImpl(), mock(ApplicationEventPublisher.class),
            new AuthTokenIssuer(tokenProvider, refreshTokens, new UserMapperImpl()), refreshTokens,
            mock(LoginAttemptService.class), blacklist, Clock.systemUTC());

    private User user(UserStatus status) {
        User user = User.create("ayse@example.com", "hash", "Ayşe", "Yılmaz", Role.USER);
        ReflectionTestUtils.setField(user, "id", 7L);
        user.setStatus(status);
        when(repository.findById(7L)).thenReturn(Optional.of(user));
        return user;
    }

    private static ErrorCode errorCodeOf(Throwable ex) {
        return ((BaseException) ex).getErrorCode();
    }

    @Test
    void refresh_consumesOldTokenAndIssuesNewPair() {
        user(UserStatus.ACTIVE);
        when(refreshTokens.consume(OLD_REFRESH)).thenReturn(Optional.of(7L));
        when(tokenProvider.generate(any())).thenReturn(
                new JwtTokenProvider.AccessToken("new.access", "jti-2", Instant.now().plusSeconds(900)));
        when(refreshTokens.create(7L)).thenReturn("new-refresh");

        LoginResult result = service.refresh(OLD_REFRESH);

        assertThat(result.response().accessToken()).isEqualTo("new.access");
        assertThat(result.refreshToken()).isEqualTo("new-refresh");
        verify(refreshTokens).consume(OLD_REFRESH);
    }

    @Test
    void refresh_unknownOrUsedToken_isRejected() {
        when(refreshTokens.consume(OLD_REFRESH)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.refresh(OLD_REFRESH))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_REFRESH_TOKEN_INVALID));
        verify(refreshTokens, never()).create(any());
    }

    @Test
    void refresh_missingCookie_isRejected() {
        when(refreshTokens.consume(null)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.refresh(null))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_REFRESH_TOKEN_INVALID));
    }

    @Test
    void refresh_bannedUser_isRejected_andGetsNoNewToken() {
        user(UserStatus.BANNED);
        when(refreshTokens.consume(OLD_REFRESH)).thenReturn(Optional.of(7L));

        assertThatThrownBy(() -> service.refresh(OLD_REFRESH))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.USER_BANNED));
        verify(refreshTokens, never()).create(any());
    }

    @Test
    void refresh_deletedUser_isRejected() {
        when(refreshTokens.consume(OLD_REFRESH)).thenReturn(Optional.of(99L));
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.refresh(OLD_REFRESH))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.AUTH_REFRESH_TOKEN_INVALID));
    }

    @Test
    void logout_revokesRefreshTokenAndBlacklistsAccessToken() {
        Instant exp = Instant.now().plusSeconds(600);
        JwtClaims access = new JwtClaims(7L, "ayse@example.com", "USER", "jti-1", exp);

        service.logout(access, OLD_REFRESH);

        verify(refreshTokens).revoke(OLD_REFRESH, 7L);
        verify(blacklist).blacklist("jti-1", exp);
    }

    @Test
    void logout_withoutCookie_stillBlacklistsAccessToken() {
        Instant exp = Instant.now().plusSeconds(600);

        service.logout(new JwtClaims(7L, "ayse@example.com", "USER", "jti-1", exp), null);

        verify(refreshTokens, never()).revoke(any(), any());
        verify(blacklist).blacklist("jti-1", exp);
    }
}
