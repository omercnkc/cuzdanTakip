package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.dto.request.RegisterRequest;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.event.UserRegisteredEvent;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapperImpl;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.auth.token.JwtTokenProvider;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.auth.token.TokenBlacklistService;
import com.cuzdan.common.exception.ConflictException;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AuthServiceRegisterTest {

    private final UserRepository repository = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4); // test hızlı olsun
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final AuthService service = new AuthService(repository, encoder, new UserMapperImpl(), publisher,
            mock(JwtTokenProvider.class), mock(RefreshTokenService.class), mock(LoginAttemptService.class),
            mock(TokenBlacklistService.class), Clock.systemUTC());

    private final RegisterRequest request =
            new RegisterRequest(" Ayşe ", "Yılmaz", "  Ayse@Example.COM ", "parola99");

    @Test
    void register_savesUserWithHashedPasswordAndUserRole() {
        when(repository.existsByEmail("ayse@example.com")).thenReturn(false);

        UserResponse response = service.register(request);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(repository).saveAndFlush(saved.capture());
        User user = saved.getValue();
        assertThat(user.getEmail()).isEqualTo("ayse@example.com");
        assertThat(user.getFirstName()).isEqualTo("Ayşe");
        assertThat(user.getRole()).isEqualTo(Role.USER);
        assertThat(user.getPasswordHash()).isNotEqualTo("parola99");
        assertThat(encoder.matches("parola99", user.getPasswordHash())).isTrue();
        assertThat(response.email()).isEqualTo("ayse@example.com");
    }

    @Test
    void register_publishesUserRegisteredEvent() {
        when(repository.existsByEmail("ayse@example.com")).thenReturn(false);

        service.register(request);

        ArgumentCaptor<UserRegisteredEvent> event = ArgumentCaptor.forClass(UserRegisteredEvent.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue().email()).isEqualTo("ayse@example.com");
        assertThat(event.getValue().firstName()).isEqualTo("Ayşe");
    }

    @Test
    void register_rejectsExistingEmail_caseInsensitive() {
        when(repository.existsByEmail("ayse@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((BaseException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.USER_EMAIL_EXISTS);
        verify(repository, never()).saveAndFlush(any());
        verify(publisher, never()).publishEvent(any());
    }

    @Test
    void register_concurrentDuplicate_isStillConflict() {
        when(repository.existsByEmail("ayse@example.com")).thenReturn(false);
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_users_email"));

        assertThatThrownBy(() -> service.register(request))
                .isInstanceOf(ConflictException.class)
                .extracting(ex -> ((BaseException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.USER_EMAIL_EXISTS);
        verify(publisher, never()).publishEvent(any());
    }
}
