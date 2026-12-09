package com.cuzdan.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminSeederTest {

    private final UserRepository repository = mock(UserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4); // test hızlı olsun

    private void run(AdminProperties properties) {
        new AdminSeeder(properties, repository, encoder).run(new DefaultApplicationArguments());
    }

    @Test
    void createsAdmin_whenNotExists() {
        when(repository.existsByEmail("admin@cuzdan.local")).thenReturn(false);

        run(new AdminProperties(" Admin@Cuzdan.local ", "Admin12345", null, null));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(repository).saveAndFlush(saved.capture());
        User admin = saved.getValue();
        assertThat(admin.getEmail()).isEqualTo("admin@cuzdan.local");
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getFirstName()).isEqualTo("Sistem");
        assertThat(admin.getPasswordHash()).isNotEqualTo("Admin12345").startsWith("$2");
        assertThat(encoder.matches("Admin12345", admin.getPasswordHash())).isTrue();
    }

    @Test
    void skips_whenAdminAlreadyExists() {
        when(repository.existsByEmail("admin@cuzdan.local")).thenReturn(true);

        run(new AdminProperties("admin@cuzdan.local", "Admin12345", null, null));

        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void skips_whenNotConfigured() {
        run(new AdminProperties("", "", null, null));

        verify(repository, never()).existsByEmail(any());
        verify(repository, never()).saveAndFlush(any());
    }
}
