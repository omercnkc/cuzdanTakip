package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.dto.request.ChangePasswordRequest;
import com.cuzdan.auth.dto.request.UpdateProfileRequest;
import com.cuzdan.auth.dto.response.LoginResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.event.UserDeactivatedEvent;
import com.cuzdan.auth.event.UserUpdatedEvent;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapperImpl;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.token.AuthTokenIssuer;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.auth.token.TokenBlacklistService;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ErrorCode;
import com.cuzdan.common.security.JwtClaims;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class UserServiceTest {

    private final UserRepository repository = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final TokenBlacklistService blacklist = mock(TokenBlacklistService.class);
    private final AuthTokenIssuer tokenIssuer = mock(AuthTokenIssuer.class);
    private final GroupBalanceService groupBalances = mock(GroupBalanceService.class);
    private final PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
    private final UserService service = new UserService(repository, new UserMapperImpl(), encoder, publisher,
            refreshTokens, blacklist, tokenIssuer, groupBalances, new TransactionTemplate(txManager));

    private final Instant exp = Instant.now().plusSeconds(600);
    private final JwtClaims access = new JwtClaims(7L, "ayse@example.com", "USER", "jti-1", exp);
    private final User user = User.create("ayse@example.com", encoder.encode("parola99"), "Ayşe", "Yılmaz", Role.USER);

    UserServiceTest() {
        ReflectionTestUtils.setField(user, "id", 7L);
        when(repository.findById(7L)).thenReturn(Optional.of(user));
    }

    private static ErrorCode errorCodeOf(Throwable ex) {
        return ((BaseException) ex).getErrorCode();
    }

    @Test
    void getMe_returnsProfile() {
        assertThat(service.getMe(7L).email()).isEqualTo("ayse@example.com");
    }

    @Test
    void getMe_unknownUser_is404() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getMe(99L))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
    }

    @Test
    void updateProfile_changesNames_andPublishesEvent() {
        UserResponse response = service.updateProfile(7L, new UpdateProfileRequest(" Fatma ", "Kaya"));

        assertThat(response.firstName()).isEqualTo("Fatma");
        assertThat(user.getLastName()).isEqualTo("Kaya");
        ArgumentCaptor<UserUpdatedEvent> event = ArgumentCaptor.forClass(UserUpdatedEvent.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(new UserUpdatedEvent(7L, "ayse@example.com", "Fatma", "Kaya"));
    }

    @Test
    void updateProfile_noChange_publishesNothing() {
        service.updateProfile(7L, new UpdateProfileRequest(" Ayşe", "Yılmaz "));

        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void changePassword_hashesNewPassword_revokesAllSessions_andIssuesNewTokens() {
        LoginResult issued = new LoginResult(new LoginResponse("new.access", 900, null), "new-refresh");
        when(tokenIssuer.issue(user)).thenReturn(issued);

        LoginResult result = service.changePassword(access, new ChangePasswordRequest("parola99", "yeniParola1"));

        assertThat(encoder.matches("yeniParola1", user.getPasswordHash())).isTrue();
        verify(refreshTokens).revokeAll(7L);
        verify(blacklist).blacklist("jti-1", exp);
        assertThat(result).isSameAs(issued);
    }

    @Test
    void changePassword_wrongCurrentPassword_is400_notTouchingSessions() {
        String oldHash = user.getPasswordHash();

        assertThatThrownBy(() -> service.changePassword(access, new ChangePasswordRequest("yanlis123", "yeniParola1")))
                .satisfies(ex -> {
                    assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.CURRENT_PASSWORD_INVALID);
                    assertThat(errorCodeOf(ex).httpStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                });
        assertThat(user.getPasswordHash()).isEqualTo(oldHash);
        verify(refreshTokens, never()).revokeAll(any());
        verify(blacklist, never()).blacklist(any(), any());
    }

    @Test
    void changePassword_sameAsOld_isRejected() {
        assertThatThrownBy(() -> service.changePassword(access, new ChangePasswordRequest("parola99", "parola99")))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.PASSWORD_SAME_AS_OLD));
        verify(refreshTokens, never()).revokeAll(any());
    }

    // ---------- hesap kapatma (5.14) ----------

    @Test
    void deactivate_balanceSettled_passivatesPublishesEventAndClosesSessions() {
        service.deactivate(access);

        assertThat(user.getStatus()).isEqualTo(UserStatus.PASSIVE);
        verify(groupBalances).requireSettled(7L);
        verify(publisher).publishEvent(new UserDeactivatedEvent(7L));
        verify(txManager).commit(any());
        verify(refreshTokens).revokeAll(7L);
        verify(blacklist).blacklist("jti-1", exp);
    }

    @Test
    void deactivate_balanceNotZero_changesNothing() {
        doThrow(new BusinessException(AuthErrorCode.GROUP_BALANCE_NOT_ZERO))
                .when(groupBalances).requireSettled(7L);

        assertThatThrownBy(() -> service.deactivate(access))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.GROUP_BALANCE_NOT_ZERO));
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(publisher, never()).publishEvent(any());
        verify(txManager, never()).getTransaction(any());
        verify(refreshTokens, never()).revokeAll(any());
        verify(blacklist, never()).blacklist(any(), any());
    }

    @Test
    void deactivate_groupServiceUnavailable_is503_andChangesNothing() {
        doThrow(new ServiceUnavailableException(CommonErrorCode.SERVICE_UNAVAILABLE))
                .when(groupBalances).requireSettled(7L);

        assertThatThrownBy(() -> service.deactivate(access))
                .satisfies(ex -> assertThat(((BaseException) ex).getHttpStatus())
                        .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(refreshTokens, never()).revokeAll(any());
    }

    @Test
    void deactivate_alreadyPassive_onlyClosesSessions() {
        user.deactivate();

        service.deactivate(access);

        verify(groupBalances, never()).requireSettled(any());
        verify(publisher, never()).publishEvent(any());
        verify(refreshTokens).revokeAll(7L);
        verify(blacklist).blacklist("jti-1", exp);
    }
}
