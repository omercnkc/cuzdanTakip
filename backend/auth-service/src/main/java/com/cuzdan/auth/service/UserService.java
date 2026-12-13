package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.request.ChangePasswordRequest;
import com.cuzdan.auth.dto.request.UpdateProfileRequest;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.event.UserDeactivatedEvent;
import com.cuzdan.auth.event.UserUpdatedEvent;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapper;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.token.AuthTokenIssuer;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.auth.token.TokenBlacklistService;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.security.JwtClaims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Giriş yapmış kullanıcının kendi hesabı (Faz 1.7). userId her zaman token'dan gelir, istekten değil. */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventPublisher;
    private final RefreshTokenService refreshTokenService;
    private final TokenBlacklistService tokenBlacklistService;
    private final AuthTokenIssuer tokenIssuer;
    private final GroupBalanceService groupBalanceService;
    private final TransactionTemplate transactionTemplate;

    @Transactional(readOnly = true)
    public UserResponse getMe(Long userId) {
        return userMapper.toResponse(findUser(userId));
    }

    /** Değişiklik yoksa olay yayınlanmaz: group-service'e boşuna mesaj gitmesin (Faz 6). */
    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = findUser(userId);
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();
        if (firstName.equals(user.getFirstName()) && lastName.equals(user.getLastName())) {
            return userMapper.toResponse(user);
        }

        user.updateProfile(firstName, lastName);
        eventPublisher.publishEvent(new UserUpdatedEvent(
                user.getId(), user.getEmail(), user.getFirstName(), user.getLastName()));
        log.info("Profil güncellendi: userId={}", userId);
        return userMapper.toResponse(user);
    }

    /**
     * Şifre değiştirme. Tüm cihazlardaki oturumlar kapanır (çalınmış bir refresh token da geçersiz olsun),
     * bu isteğin access token'ı kara listeye alınır ve bu cihaza yeni token çifti verilir.
     * Refresh cookie bu isteğe gelmez (Path=/api/auth), bu yüzden "bu cihaz hariç" denemez; hepsi silinir.
     */
    @Transactional
    public LoginResult changePassword(JwtClaims accessToken, ChangePasswordRequest request) {
        User user = findUser(accessToken.userId());
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BusinessException(AuthErrorCode.CURRENT_PASSWORD_INVALID);
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessException(AuthErrorCode.PASSWORD_SAME_AS_OLD);
        }

        user.changePassword(passwordEncoder.encode(request.newPassword()));
        refreshTokenService.revokeAll(user.getId());
        tokenBlacklistService.blacklist(accessToken.jti(), accessToken.expiresAt());
        log.info("Şifre değiştirildi, tüm oturumlar kapatıldı: userId={}", user.getId());
        return tokenIssuer.issue(user);
    }

    /**
     * Hesap kapatma (DELETE /api/users/me, plan §5.1 S8). Sıra:
     * <ol>
     *   <li>group-service'e tüm grup bakiyeleri sorulur; sıfır değilse 422, doğrulanamazsa 503 ve hiçbir şey
     *       değişmez</li>
     *   <li>kısa bir transaction'da durum PASSIVE yapılır ve user.deactivated olayı yayınlanır (commit sonrası)</li>
     *   <li>tüm refresh token'lar silinir, bu isteğin access token'ı kara listeye alınır</li>
     * </ol>
     * Uzak çağrı bilerek transaction dışında: group-service'in 2 sn × 2 deneme beklemesi boyunca DB bağlantısı
     * tutulmaz. Kontrol ile kapatma arasında gruba harcama eklenmesi ihtimali kabul edildi; Faz 6'da
     * user.deactivated ile üyelik pasife alınır ve bakiye grupta görünür kalır.
     * <p>
     * Zaten kapalı hesap (başka cihazdaki henüz süresi dolmamış access token ile): tekrar kontrol ve olay yok,
     * yalnızca oturumlar temizlenir; istek yine 204 döner.
     */
    public void deactivate(JwtClaims accessToken) {
        Long userId = accessToken.userId();
        User user = findUser(userId);
        if (user.getStatus() != UserStatus.PASSIVE) {
            groupBalanceService.requireSettled(userId);
            transactionTemplate.executeWithoutResult(status -> {
                User fresh = findUser(userId);
                fresh.deactivate();
                eventPublisher.publishEvent(new UserDeactivatedEvent(userId));
            });
            log.info("Hesap kapatıldı: userId={}", userId);
        }
        refreshTokenService.revokeAll(userId);
        tokenBlacklistService.blacklist(accessToken.jti(), accessToken.expiresAt());
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException(CommonErrorCode.RESOURCE_NOT_FOUND, "Kullanıcı"));
    }
}
