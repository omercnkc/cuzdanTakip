package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.request.AdminUserFilter;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.mapper.UserMapper;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.auth.repository.UserSpecifications;
import com.cuzdan.auth.token.BannedUserStore;
import com.cuzdan.auth.token.RefreshTokenService;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ConflictException;
import com.cuzdan.common.exception.ResourceNotFoundException;
import com.cuzdan.common.web.PageResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin kullanıcı yönetimi (Faz 7.1, plan §13.2). Admin yalnızca hesap bilgilerini görür; finansal veri bu servisin
 * zaten elinde değildir. Kurallar:
 * <ul>
 *   <li>Admin kendi durumunu değiştiremez (kendini engelleyemez)</li>
 *   <li>Son aktif admin'in rolü kaldırılamaz ve son aktif admin engellenemez</li>
 *   <li>Kullanıcının kendi kapattığı hesap (PASSIVE) admin tarafından açılamaz/engellenemez</li>
 *   <li>Engellenen kullanıcının oturumu hemen düşer: refresh token'ları silinir, {@code auth:banned:{id}} yazılır</li>
 * </ul>
 * Rol değişikliği oturumları kapatmaz: JWT'deki rol en fazla access token ömrü (15 dk) kadar eski kalır; bir sonraki
 * refresh yeni rolü veritabanından okur. Admin yetkisi alınan kullanıcı bu sürede panel verisi görebilir ama panel
 * finansal veri içermediği için bu bilinçli olarak kabul edildi.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserService {

    static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Istanbul");
    static final Set<String> SORTABLE = Set.of("createdAt", "email", "firstName", "lastName", "lastLoginAt");
    private static final SortWhitelist SORTS =
            new SortWhitelist(SORTABLE, Sort.by(Sort.Order.desc("createdAt")), Sort.Order.desc("id"));

    private final UserRepository userRepository;
    private final UserMapper userMapper;
    private final RefreshTokenService refreshTokenService;
    private final BannedUserStore bannedUserStore;

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(AdminUserFilter filter, Pageable pageable) {
        return PageResponse.of(userRepository.findAll(toSpecification(filter), SORTS.sanitize(pageable)),
                userMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public UserResponse get(Long id) {
        return userMapper.toResponse(findUser(id));
    }

    /**
     * Engelle (BANNED) ya da engeli kaldır (ACTIVE). Aynı duruma geçiş hiçbir şey yapmaz. Redis işlemleri
     * transaction içinde en sonda: Redis hata verirse durum değişikliği de geri alınır (500), yarım engelleme olmaz.
     */
    @Transactional
    public UserResponse changeStatus(Long adminId, Long userId, UserStatus status) {
        if (adminId.equals(userId)) {
            throw new BusinessException(AuthErrorCode.ADMIN_CANNOT_CHANGE_OWN_STATUS);
        }
        User user = findUser(userId);
        if (user.getStatus() == UserStatus.PASSIVE) {
            throw new ConflictException(AuthErrorCode.USER_ACCOUNT_CLOSED);
        }
        if (user.getStatus() == status) {
            return userMapper.toResponse(user);
        }
        if (status == UserStatus.BANNED) {
            if (user.getRole() == Role.ADMIN) {
                requireAnotherActiveAdmin(userId);
            }
            user.ban();
            refreshTokenService.revokeAll(userId);
            bannedUserStore.ban(userId);
        } else {
            user.activate();
            bannedUserStore.unban(userId);
        }
        log.info("Admin kullanıcı durumunu değiştirdi: adminId={}, userId={}, status={}", adminId, userId, status);
        return userMapper.toResponse(user);
    }

    /** Admin kendi rolünü de bırakabilir; yeter ki başka aktif admin kalsın. */
    @Transactional
    public UserResponse changeRole(Long adminId, Long userId, Role role) {
        User user = findUser(userId);
        if (user.getRole() == role) {
            return userMapper.toResponse(user);
        }
        if (user.getRole() == Role.ADMIN && user.getStatus() == UserStatus.ACTIVE) {
            requireAnotherActiveAdmin(userId);
        }
        user.changeRole(role);
        log.info("Admin kullanıcı rolünü değiştirdi: adminId={}, userId={}, role={}", adminId, userId, role);
        return userMapper.toResponse(user);
    }

    /** Kilitli okuma: eşzamanlı iki işlem aynı "son admin"i birlikte kaldıramaz (bkz. UserRepository). */
    private void requireAnotherActiveAdmin(Long userId) {
        boolean anotherExists = userRepository.lockActiveAdmins().stream().anyMatch(a -> !a.getId().equals(userId));
        if (!anotherExists) {
            throw new BusinessException(AuthErrorCode.LAST_ADMIN);
        }
    }

    private User findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(CommonErrorCode.RESOURCE_NOT_FOUND, "Kullanıcı"));
    }

    /** Kayıt tarihi filtreleri gün olarak gelir; Istanbul takviminde [from 00:00, to+1 00:00) aralığına çevrilir. */
    static Specification<User> toSpecification(AdminUserFilter filter) {
        List<Specification<User>> specs = new ArrayList<>();
        if (filter.search() != null && !filter.search().isBlank()) {
            specs.add(UserSpecifications.matches(filter.search()));
        }
        if (filter.role() != null) {
            specs.add(UserSpecifications.hasRole(filter.role()));
        }
        if (filter.status() != null) {
            specs.add(UserSpecifications.hasStatus(filter.status()));
        }
        if (filter.registeredFrom() != null) {
            specs.add(UserSpecifications.createdFrom(startOfDay(filter.registeredFrom())));
        }
        if (filter.registeredTo() != null) {
            specs.add(UserSpecifications.createdBefore(startOfDay(filter.registeredTo().plusDays(1))));
        }
        return Specification.allOf(specs);
    }

    static Instant startOfDay(LocalDate date) {
        return date.atStartOfDay(BUSINESS_ZONE).toInstant();
    }
}
