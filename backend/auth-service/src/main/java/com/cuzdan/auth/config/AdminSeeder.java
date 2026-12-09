package com.cuzdan.auth.config;

import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Uygulama açıldığında ilk admin hesabını oluşturur (Faz 1.1).
 * Aynı e-postayla kullanıcı varsa hiçbir şey yapmaz: mevcut hesabın rolü veya şifresi değiştirilmez.
 * Birden fazla instance aynı anda açılırsa ikincisi unique index'e takılır ve bunu "zaten var" sayar.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(AdminProperties.class)
public class AdminSeeder implements ApplicationRunner {

    private final AdminProperties properties;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!properties.isConfigured()) {
            log.warn("ADMIN_EMAIL / ADMIN_PASSWORD tanımlı değil; ilk admin oluşturulmadı");
            return;
        }
        String email = User.normalizeEmail(properties.email());
        if (userRepository.existsByEmail(email)) {
            log.info("Admin hesabı zaten var, atlandı: {}", email);
            return;
        }
        User admin = User.create(email, passwordEncoder.encode(properties.password()),
                properties.firstName(), properties.lastName(), Role.ADMIN);
        try {
            userRepository.saveAndFlush(admin);
            log.info("İlk admin hesabı oluşturuldu: {}", email);
        } catch (DataIntegrityViolationException ex) {
            log.info("Admin hesabı başka bir instance tarafından oluşturulmuş, atlandı: {}", email);
        }
    }
}
