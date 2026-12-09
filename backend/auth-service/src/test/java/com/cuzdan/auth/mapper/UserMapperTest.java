package com.cuzdan.auth.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.auth.dto.response.UserContactResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.dto.response.UserSummaryResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import java.util.List;
import org.junit.jupiter.api.Test;

class UserMapperTest {

    private final UserMapper mapper = new UserMapperImpl();
    private final User user = User.create("ayse@example.com", "$2a$10$hash", "Ayşe", "Yılmaz", Role.USER);

    @Test
    void toResponse_copiesProfileFields() {
        UserResponse response = mapper.toResponse(user);

        assertThat(response.email()).isEqualTo("ayse@example.com");
        assertThat(response.firstName()).isEqualTo("Ayşe");
        assertThat(response.lastName()).isEqualTo("Yılmaz");
        assertThat(response.role()).isEqualTo(Role.USER);
        assertThat(response.status()).isEqualTo(UserStatus.ACTIVE);
        assertThat(response.defaultCurrency()).isEqualTo("TRY");
    }

    @Test
    void toResponse_neverExposesPasswordHash() {
        assertThat(mapper.toResponse(user).toString()).doesNotContain("$2a$10$hash");
    }

    @Test
    void toSummaries_mapsEachUser() {
        User other = User.create("can@example.com", "h", "Can", "Demir", Role.USER);

        List<UserSummaryResponse> summaries = mapper.toSummaries(List.of(user, other));

        assertThat(summaries).extracting(UserSummaryResponse::email)
                .containsExactly("ayse@example.com", "can@example.com");
    }

    @Test
    void toContact_hasEmailAndFirstName() {
        assertThat(mapper.toContact(user)).isEqualTo(new UserContactResponse("ayse@example.com", "Ayşe"));
    }
}
