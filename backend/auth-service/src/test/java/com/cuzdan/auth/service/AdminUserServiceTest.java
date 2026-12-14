package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.dto.request.AdminUserFilter;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapperImpl;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.token.BannedUserStore;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.common.exception.BaseException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

class AdminUserServiceTest {

    private static final Long ADMIN_ID = 1L;

    private final UserRepository repository = mock(UserRepository.class);
    private final RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
    private final BannedUserStore bannedUsers = mock(BannedUserStore.class);
    private final AdminUserService service =
            new AdminUserService(repository, new UserMapperImpl(), refreshTokens, bannedUsers);

    private final User admin = user(ADMIN_ID, Role.ADMIN, UserStatus.ACTIVE);

    private static User user(Long id, Role role, UserStatus status) {
        User user = User.create("u" + id + "@example.com", "hash", "Ad" + id, "Soyad", role);
        ReflectionTestUtils.setField(user, "id", id);
        user.setStatus(status);
        return user;
    }

    private User given(Long id, Role role, UserStatus status) {
        User user = user(id, role, status);
        when(repository.findById(id)).thenReturn(Optional.of(user));
        return user;
    }

    private static ErrorCode errorCodeOf(Throwable ex) {
        return ((BaseException) ex).getErrorCode();
    }

    // ---------- liste ----------

    @Test
    void list_defaultSortIsNewestFirst_withIdTieBreaker() {
        when(repository.findAll(ArgumentMatchers.<Specification<User>>any(), any(Pageable.class))).thenReturn(new PageImpl<>(List.of(admin)));

        var page = service.list(new AdminUserFilter(null, null, null, null, null), PageRequest.of(0, 20));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findAll(ArgumentMatchers.<Specification<User>>any(), pageable.capture());
        assertThat(pageable.getValue().getSort())
                .isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        assertThat(page.content()).extracting(UserResponse::email).containsExactly("u1@example.com");
    }

    @Test
    void list_unknownSortField_is400() {
        Pageable bySecret = PageRequest.of(0, 20, Sort.by("passwordHash"));

        assertThatThrownBy(() -> service.list(new AdminUserFilter(null, null, null, null, null), bySecret))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.INVALID_SORT_FIELD))
                .satisfies(ex -> assertThat(((BaseException) ex).getErrorCode().httpStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void registrationDates_areIstanbulDayBoundaries() {
        // 1 Aralık 00:00 İstanbul = 30 Kasım 21:00 UTC; bitiş günü dahil olduğu için üst sınır ertesi gün 00:00
        assertThat(AdminUserService.startOfDay(LocalDate.of(2026, 12, 1))).isEqualTo(Instant.parse("2026-11-30T21:00:00Z"));
        assertThat(AdminUserService.startOfDay(LocalDate.of(2026, 12, 31).plusDays(1)))
                .isEqualTo(Instant.parse("2026-12-31T21:00:00Z"));
    }

    @Test
    void get_missingUser_is404() {
        when(repository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(99L))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(CommonErrorCode.RESOURCE_NOT_FOUND));
    }

    // ---------- durum ----------

    @Test
    void ban_revokesSessionsAndMarksUserInRedis() {
        User target = given(7L, Role.USER, UserStatus.ACTIVE);

        UserResponse response = service.changeStatus(ADMIN_ID, 7L, UserStatus.BANNED);

        assertThat(target.getStatus()).isEqualTo(UserStatus.BANNED);
        assertThat(response.status()).isEqualTo(UserStatus.BANNED);
        verify(refreshTokens).revokeAll(7L);
        verify(bannedUsers).ban(7L);
    }

    @Test
    void unban_activatesAndClearsRedisMark_withoutTouchingSessions() {
        User target = given(7L, Role.USER, UserStatus.BANNED);

        service.changeStatus(ADMIN_ID, 7L, UserStatus.ACTIVE);

        assertThat(target.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(bannedUsers).unban(7L);
        verifyNoInteractions(refreshTokens);
    }

    @Test
    void sameStatus_isNoOp() {
        given(7L, Role.USER, UserStatus.BANNED);

        service.changeStatus(ADMIN_ID, 7L, UserStatus.BANNED);

        verifyNoInteractions(refreshTokens, bannedUsers);
    }

    @Test
    void adminCannotChangeOwnStatus() {
        assertThatThrownBy(() -> service.changeStatus(ADMIN_ID, ADMIN_ID, UserStatus.BANNED))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.ADMIN_CANNOT_CHANGE_OWN_STATUS));
        verify(repository, never()).findById(any());
    }

    @Test
    void closedAccount_cannotBeBannedOrReopened() {
        given(7L, Role.USER, UserStatus.PASSIVE);

        assertThatThrownBy(() -> service.changeStatus(ADMIN_ID, 7L, UserStatus.ACTIVE))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.USER_ACCOUNT_CLOSED));
        assertThatThrownBy(() -> service.changeStatus(ADMIN_ID, 7L, UserStatus.BANNED))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.USER_ACCOUNT_CLOSED));
        verifyNoInteractions(refreshTokens, bannedUsers);
    }

    @Test
    void banningAnotherAdmin_allowedWhileAnotherActiveAdminRemains() {
        User other = given(2L, Role.ADMIN, UserStatus.ACTIVE);
        when(repository.lockActiveAdmins()).thenReturn(List.of(admin, other));

        service.changeStatus(ADMIN_ID, 2L, UserStatus.BANNED);

        assertThat(other.getStatus()).isEqualTo(UserStatus.BANNED);
    }

    @Test
    void banningLastActiveAdmin_isRejected() {
        // Eşzamanlı senaryo: bu admin'i başka bir işlem zaten engellemiş, kilitli okumada yalnızca hedef kalmış
        given(2L, Role.ADMIN, UserStatus.ACTIVE);
        when(repository.lockActiveAdmins()).thenReturn(List.of(user(2L, Role.ADMIN, UserStatus.ACTIVE)));

        assertThatThrownBy(() -> service.changeStatus(ADMIN_ID, 2L, UserStatus.BANNED))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.LAST_ADMIN));
        verifyNoInteractions(refreshTokens, bannedUsers);
    }

    // ---------- rol ----------

    @Test
    void promoteUser_doesNotCheckAdminCount() {
        User target = given(7L, Role.USER, UserStatus.ACTIVE);

        service.changeRole(ADMIN_ID, 7L, Role.ADMIN);

        assertThat(target.getRole()).isEqualTo(Role.ADMIN);
        verify(repository, never()).lockActiveAdmins();
    }

    @Test
    void demotingLastActiveAdmin_isRejected_evenIfItIsSelf() {
        when(repository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(repository.lockActiveAdmins()).thenReturn(List.of(admin));

        assertThatThrownBy(() -> service.changeRole(ADMIN_ID, ADMIN_ID, Role.USER))
                .satisfies(ex -> assertThat(errorCodeOf(ex)).isEqualTo(AuthErrorCode.LAST_ADMIN))
                .satisfies(ex -> assertThat(((BaseException) ex).getErrorCode().httpStatus())
                        .isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT));
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    void adminMayDemoteSelf_whenAnotherActiveAdminExists() {
        when(repository.findById(ADMIN_ID)).thenReturn(Optional.of(admin));
        when(repository.lockActiveAdmins()).thenReturn(List.of(admin, user(2L, Role.ADMIN, UserStatus.ACTIVE)));

        service.changeRole(ADMIN_ID, ADMIN_ID, Role.USER);

        assertThat(admin.getRole()).isEqualTo(Role.USER);
    }

    @Test
    void demotingBannedAdmin_needsNoCount() {
        // Engelli admin zaten "aktif admin" sayılmaz; rolünü almak paneli yöneticisiz bırakmaz
        User target = given(2L, Role.ADMIN, UserStatus.BANNED);

        service.changeRole(ADMIN_ID, 2L, Role.USER);

        assertThat(target.getRole()).isEqualTo(Role.USER);
        verify(repository, never()).lockActiveAdmins();
    }
}
