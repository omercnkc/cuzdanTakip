package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.dto.request.AnnouncementRequest;
import com.cuzdan.auth.dto.response.AnnouncementResponse;
import com.cuzdan.auth.entity.Announcement;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.event.AnnouncementCreatedEvent;
import com.cuzdan.auth.repository.AnnouncementRepository;
import com.cuzdan.auth.repository.UserRepository;
import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

class AnnouncementServiceTest {

    private final AnnouncementRepository announcements = mock(AnnouncementRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
    private final AnnouncementService service = new AnnouncementService(announcements, users, publisher);

    private final User admin = User.create("admin@example.com", "hash", "Zeynep", "Kaya", Role.ADMIN);

    AnnouncementServiceTest() {
        ReflectionTestUtils.setField(admin, "id", 1L);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(announcements.save(any())).thenAnswer(inv -> {
            Announcement a = inv.getArgument(0);
            ReflectionTestUtils.setField(a, "id", 42L);
            ReflectionTestUtils.setField(a, "createdAt", Instant.parse("2026-12-14T10:00:00Z"));
            return a;
        });
    }

    private static Announcement saved(long id, long authorId) {
        Announcement a = Announcement.create("Başlık " + id, "Mesaj", authorId);
        ReflectionTestUtils.setField(a, "id", id);
        return a;
    }

    @Test
    void create_savesTrimmedText_andPublishesEventWithSameContent() {
        AnnouncementResponse response = service.create(1L,
                new AnnouncementRequest("  Planlı bakım  ", "  Pazar 02:00–04:00 arası erişilemeyecek.  "));

        ArgumentCaptor<AnnouncementCreatedEvent> event = ArgumentCaptor.forClass(AnnouncementCreatedEvent.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue()).isEqualTo(
                new AnnouncementCreatedEvent(42L, "Planlı bakım", "Pazar 02:00–04:00 arası erişilemeyecek."));
        assertThat(event.getValue().eventType()).isEqualTo("admin.announcement.created");
        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.createdByName()).isEqualTo("Zeynep Kaya");
    }

    @Test
    void list_isNewestFirst_ignoresClientSort_andResolvesAuthorNamesInOneQuery() {
        when(announcements.findAll(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(saved(2, 1), saved(1, 9))));
        when(users.findAllById(any())).thenReturn(List.of(admin));

        var page = service.list(PageRequest.of(0, 20, Sort.by("title")));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(announcements).findAll(pageable.capture());
        assertThat(pageable.getValue().getSort()).isEqualTo(AnnouncementService.NEWEST_FIRST);
        assertThat(page.content()).extracting(AnnouncementResponse::createdByName)
                .containsExactly("Zeynep Kaya", null); // 9 numaralı yazar bulunamadı: ad boş, kayıt yine listelenir
    }

    /** Sözleşme: notification-service IncomingEvents.AnnouncementCreated(announcementId, title, message) bekler. */
    @Test
    void eventFieldNames_matchNotificationServiceContract() {
        assertThat(Arrays.stream(AnnouncementCreatedEvent.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("announcementId", "title", "message");
    }
}
