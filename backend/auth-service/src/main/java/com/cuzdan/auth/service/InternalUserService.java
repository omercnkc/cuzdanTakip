package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.response.UserContactResponse;
import com.cuzdan.auth.dto.response.UserSummaryResponse;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.mapper.UserMapper;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ResourceNotFoundException;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Servisler arası kullanıcı sorguları (Faz 1.8, plan §5.1). Yalnızca okuma yapar. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InternalUserService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    public UserSummaryResponse getSummary(Long id) {
        return userMapper.toSummary(findUser(id));
    }

    public UserContactResponse getContact(Long id) {
        return userMapper.toContact(findUser(id));
    }

    /**
     * İstenen sırayla döner; tekrar eden id'ler bir kez, bulunamayan id'ler hiç yer almaz.
     * Çağıran taraf eksik kalanları kendisi fark eder (ör. group-service fallback'i).
     */
    public List<UserSummaryResponse> getSummaries(Collection<Long> ids) {
        LinkedHashSet<Long> uniqueIds = ids.stream().filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (uniqueIds.isEmpty()) {
            return List.of();
        }
        Map<Long, User> byId = userRepository.findAllById(uniqueIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return userMapper.toSummaries(uniqueIds.stream().map(byId::get).filter(Objects::nonNull).toList());
    }

    /** Kayıtlı değilse 404: group-service bunu "davet edilen kişi henüz üye değil" olarak yorumlar (S1). */
    public UserSummaryResponse getByEmail(String email) {
        return userRepository.findByEmail(User.normalizeEmail(email))
                .map(userMapper::toSummary)
                .orElseThrow(() -> new ResourceNotFoundException(CommonErrorCode.RESOURCE_NOT_FOUND, "Kullanıcı"));
    }

    public List<Long> getActiveIds() {
        return userRepository.findIdsByStatus(UserStatus.ACTIVE);
    }

    private User findUser(Long id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(CommonErrorCode.RESOURCE_NOT_FOUND, "Kullanıcı"));
    }
}
