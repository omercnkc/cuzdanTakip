package com.cuzdan.auth.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.cuzdan.common.security.CurrentUserRoles;
import org.junit.jupiter.api.Test;

class RoleTest {

    @Test
    void roleNames_matchCommonLibConstants() {
        assertThat(Role.USER.name()).isEqualTo(CurrentUserRoles.USER);
        assertThat(Role.ADMIN.name()).isEqualTo(CurrentUserRoles.ADMIN);
    }
}
