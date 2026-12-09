package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.request.RegisterRequest;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.event.UserRegisteredEvent;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapper;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.common.exception.ConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Yeni kullanıcı kaydı (Faz 1.3). Rol her zaman USER'dır; istekten rol alınmaz.
     * Olay transaction içinde yayınlanır ama dinleyiciler commit sonrası çalışır.
     */
    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = User.normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException(AuthErrorCode.USER_EMAIL_EXISTS);
        }

        User user = User.create(email, passwordEncoder.encode(request.password()),
                request.firstName(), request.lastName(), Role.USER);
        try {
            // flush: unique index ihlali burada (commit'te değil) patlasın ki 409'a çevirebilelim
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            // existsByEmail ile save arasında aynı e-postayla başka bir kayıt girdi (eşzamanlı istek)
            throw new ConflictException(AuthErrorCode.USER_EMAIL_EXISTS, ex);
        }

        eventPublisher.publishEvent(new UserRegisteredEvent(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName()));
        log.info("Yeni kullanıcı kaydoldu: userId={}", user.getId());
        return userMapper.toResponse(user);
    }
}
