package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.dto.response.UserContactResponse;
import com.cuzdan.auth.dto.response.UserSummaryResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.mapper.UserMapperImpl;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class InternalUserServiceTest {

    private final UserRepository repository = mock(UserRepository.class);
    private final InternalUserService service = new InternalUserService(repository, new UserMapperImpl());

    private static User user(long id, String email) {
        User user = User.create(email, "hash", "Ad" + id, "Soyad", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    @Test
    void getSummary_returnsContractFields() {
        when(repository.findById(3L)).thenReturn(Optional.of(user(3, "c@x.com")));

        assertThat(service.getSummary(3L))
                .isEqualTo(new UserSummaryResponse(3L, "Ad3", "Soyad", "c@x.com", UserStatus.ACTIVE));
    }

    @Test
    void getSummary_unknownId_is404() {
        when(repository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSummary(9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getContact_returnsEmailAndFirstName() {
        when(repository.findById(3L)).thenReturn(Optional.of(user(3, "c@x.com")));

        assertThat(service.getContact(3L)).isEqualTo(new UserContactResponse("c@x.com", "Ad3"));
    }

    @Test
    void getSummaries_keepsRequestedOrder_dedupes_andSkipsMissing() {
        // Repository sırayı garanti etmez: bilerek ters sırada döndürülür
        when(repository.findAllById(new LinkedHashSet<>(List.of(3L, 1L, 7L))))
                .thenReturn(List.of(user(1, "a@x.com"), user(3, "c@x.com")));

        List<UserSummaryResponse> result = service.getSummaries(List.of(3L, 1L, 3L, 7L));

        assertThat(result).extracting(UserSummaryResponse::id).containsExactly(3L, 1L);
    }

    @Test
    void getSummaries_emptyOrNullIds_doesNotQuery() {
        assertThat(service.getSummaries(List.of())).isEmpty();
        assertThat(service.getSummaries(Arrays.asList((Long) null))).isEmpty();
        verify(repository, never()).findAllById(any());
    }

    @Test
    void getByEmail_normalizesBeforeLookup() {
        when(repository.findByEmail("ayse@example.com")).thenReturn(Optional.of(user(5, "ayse@example.com")));

        assertThat(service.getByEmail(" Ayse@Example.COM ").id()).isEqualTo(5L);
    }

    @Test
    void getByEmail_notRegistered_is404() {
        when(repository.findByEmail("yok@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getByEmail("yok@example.com")).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void getActiveIds_asksOnlyForActiveUsers() {
        when(repository.findIdsByStatus(UserStatus.ACTIVE)).thenReturn(List.of(1L, 4L));

        assertThat(service.getActiveIds()).containsExactly(1L, 4L);
    }
}
