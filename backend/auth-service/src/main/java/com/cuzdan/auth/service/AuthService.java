package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.request.LoginRequest;
import com.cuzdan.auth.dto.request.RegisterRequest;
import com.cuzdan.auth.dto.response.LoginResponse;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.event.UserRegisteredEvent;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapper;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.token.JwtTokenProvider;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.auth.token.TokenBlacklistService;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ForbiddenException;
import com.cuzdan.common.exception.UnauthorizedException;
import com.cuzdan.common.security.JwtClaims;
import java.time.Clock;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final LoginAttemptService loginAttemptService;
    private final TokenBlacklistService tokenBlacklistService;
    private final Clock clock;

    /**
     * Kullanıcı bulunamadığında da bir BCrypt karşılaştırması yapılsın diye kullanılan sahte hash.
     * Yoksa "e-posta yok" yanıtı ~1 ms, "şifre yanlış" ~80 ms sürer ve süre farkından kayıtlı
     * e-postalar anlaşılabilir (timing attack).
     */
    private final String dummyPasswordHash;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, UserMapper userMapper,
                       ApplicationEventPublisher eventPublisher, JwtTokenProvider jwtTokenProvider,
                       RefreshTokenService refreshTokenService, LoginAttemptService loginAttemptService,
                       TokenBlacklistService tokenBlacklistService, Clock clock) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.userMapper = userMapper;
        this.eventPublisher = eventPublisher;
        this.jwtTokenProvider = jwtTokenProvider;
        this.refreshTokenService = refreshTokenService;
        this.loginAttemptService = loginAttemptService;
        this.tokenBlacklistService = tokenBlacklistService;
        this.clock = clock;
        this.dummyPasswordHash = passwordEncoder.encode("timing-attack-dummy-password");
    }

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

    /**
     * Giriş (Faz 1.4, 1.5). Sıra bilinçli:
     * <ol>
     *   <li>Kilit kontrolü: kilitliyken şifre hiç denenmez (yoksa 401/423 farkı doğru şifreyi ele verirdi)</li>
     *   <li>Şifre: yanlışsa sayaç artar</li>
     *   <li>Hesap durumu: şifreyi bilmeyen biri hesabın engelli olduğunu öğrenemesin</li>
     * </ol>
     */
    @Transactional
    public LoginResult login(LoginRequest request) {
        String email = User.normalizeEmail(request.email());
        loginAttemptService.checkNotLocked(email);

        User user = userRepository.findByEmail(email).orElse(null);

        String hashToCheck = user != null ? user.getPasswordHash() : dummyPasswordHash;
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);
        if (user == null || !passwordMatches) {
            log.info("Başarısız giriş denemesi"); // e-posta loglanmaz (kişisel veri)
            loginAttemptService.recordFailure(email);
            throw new UnauthorizedException(AuthErrorCode.AUTH_INVALID_CREDENTIALS);
        }
        // Şifre doğruysa sayaç sıfırlanır; hesap engelli olsa bile şifre artık tahmin edilmiyor demektir
        loginAttemptService.reset(email);

        requireActive(user);

        user.recordLogin(clock.instant()); // dirty checking: commit'te UPDATE users SET last_login_at
        log.info("Giriş yapıldı: userId={}", user.getId());
        return issueTokens(user);
    }

    /**
     * Refresh token rotasyonu (Faz 1.6): eski token tüketilir (tek kullanımlık), yerine yenisi verilir.
     * Engelli veya kapatılmış hesap refresh yapamaz; böylece engellenen kullanıcının oturumu en geç
     * bir sonraki refresh'te düşer.
     */
    @Transactional(readOnly = true)
    public LoginResult refresh(String refreshToken) {
        Long userId = refreshTokenService.consume(refreshToken)
                .orElseThrow(() -> new UnauthorizedException(AuthErrorCode.AUTH_REFRESH_TOKEN_INVALID));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException(AuthErrorCode.AUTH_REFRESH_TOKEN_INVALID));
        requireActive(user);
        return issueTokens(user);
    }

    /**
     * Çıkış (Faz 1.6): refresh token silinir, access token'ın jti'si kalan ömrü kadar kara listeye alınır.
     * Kara listeyi gateway kontrol eder (Faz 1.10).
     *
     * @param refreshToken cookie'deki değer; yoksa (null) yalnızca access token geçersiz kılınır
     */
    public void logout(JwtClaims accessToken, String refreshToken) {
        if (refreshToken != null) {
            refreshTokenService.revoke(refreshToken, accessToken.userId());
        }
        tokenBlacklistService.blacklist(accessToken.jti(), accessToken.expiresAt());
        log.info("Çıkış yapıldı: userId={}", accessToken.userId());
    }

    private static void requireActive(User user) {
        if (user.getStatus() == UserStatus.BANNED) {
            throw new ForbiddenException(AuthErrorCode.USER_BANNED);
        }
        if (user.getStatus() == UserStatus.PASSIVE) {
            throw new ForbiddenException(AuthErrorCode.USER_DEACTIVATED);
        }
    }

    private LoginResult issueTokens(User user) {
        JwtTokenProvider.AccessToken accessToken = jwtTokenProvider.generate(user);
        String refreshToken = refreshTokenService.create(user.getId());
        LoginResponse response = new LoginResponse(
                accessToken.value(), jwtTokenProvider.ttlSeconds(), userMapper.toResponse(user));
        return new LoginResult(response, refreshToken);
    }
}
