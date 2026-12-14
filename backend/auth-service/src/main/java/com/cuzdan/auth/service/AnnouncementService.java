package com.cuzdan.auth.service;

import com.cuzdan.auth.dto.request.AnnouncementRequest;
import com.cuzdan.auth.dto.response.AnnouncementResponse;
import com.cuzdan.auth.entity.Announcement;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.event.AnnouncementCreatedEvent;
import com.cuzdan.auth.repository.AnnouncementRepository;
import com.cuzdan.auth.repository.UserRepository;
import com.cuzdan.common.web.PageResponse;
import java.util.HashSet;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin duyuruları (Faz 7.3, plan §13.2). Duyuru kaydedilir ve aynı transaction'da
 * {@code admin.announcement.created} yayınlanır; IntegrationEventRelay olayı commit sonrası RabbitMQ'ya gönderir.
 * Böylece kayıt geri alınırsa olay da gitmez, olay giderse kayıt da vardır.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnnouncementService {

    static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final AnnouncementRepository announcementRepository;
    private final UserRepository userRepository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public AnnouncementResponse create(Long adminId, AnnouncementRequest request) {
        Announcement announcement = announcementRepository.save(
                Announcement.create(request.title(), request.message(), adminId));
        eventPublisher.publishEvent(new AnnouncementCreatedEvent(
                announcement.getId(), announcement.getTitle(), announcement.getMessage()));
        log.info("Duyuru yayınlandı: id={}, adminId={}", announcement.getId(), adminId);
        return toResponse(announcement, userRepository.findById(adminId).map(AnnouncementService::fullName).orElse(null));
    }

    /** Geçmiş: en yeni önce (istemcinin sort parametresi yok sayılır). Yazar adları tek sorguyla alınır. */
    @Transactional(readOnly = true)
    public PageResponse<AnnouncementResponse> list(Pageable pageable) {
        Page<Announcement> page = announcementRepository.findAll(
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), NEWEST_FIRST));
        var authorIds = page.getContent().stream().map(Announcement::getCreatedBy).collect(Collectors.toCollection(HashSet::new));
        Map<Long, String> names = userRepository.findAllById(authorIds).stream()
                .collect(Collectors.toMap(User::getId, AnnouncementService::fullName));
        return PageResponse.of(page, a -> toResponse(a, names.get(a.getCreatedBy())));
    }

    private static String fullName(User user) {
        return user.getFirstName() + " " + user.getLastName();
    }

    private static AnnouncementResponse toResponse(Announcement a, String authorName) {
        return new AnnouncementResponse(a.getId(), a.getTitle(), a.getMessage(), a.getCreatedBy(), authorName,
                a.getCreatedAt());
    }
}
