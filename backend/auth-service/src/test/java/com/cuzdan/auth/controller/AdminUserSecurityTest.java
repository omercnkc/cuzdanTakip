package com.cuzdan.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.auth.config.AuthTokenProperties;
import com.cuzdan.auth.dto.request.AdminUserFilter;
import com.cuzdan.auth.dto.response.UserResponse;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.entity.UserStatus;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.auth.service.AdminDashboardService;
import com.cuzdan.auth.service.AnnouncementService;
import com.cuzdan.auth.dto.request.AnnouncementRequest;
import com.cuzdan.auth.dto.response.AnnouncementResponse;
import com.cuzdan.auth.service.AdminUserService;
import com.cuzdan.auth.token.JwtTokenProvider;
import com.cuzdan.common.autoconfigure.CommonJwtAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonSecurityAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonWebAutoConfiguration;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.web.PageResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Admin kullanıcı uç noktaları (Faz 7.1): gerçek güvenlik zinciri ve GlobalExceptionHandler, servis mock.
 * USER rolü → 403 (servise hiç ulaşmaz), ADMIN → işlem yapılır; admin kimliği token'dan gelir.
 */
@WebMvcTest(controllers = {AdminUserController.class, AdminDashboardController.class,
        AdminAnnouncementController.class},
        properties = {
                "cuzdan.security.jwt-secret=" + AdminUserSecurityTest.SECRET,
                "cuzdan.security.internal-api-key=test-internal-key",
                "eureka.client.enabled=false"
        })
@ImportAutoConfiguration({CommonJwtAutoConfiguration.class, CommonWebAutoConfiguration.class,
        CommonSecurityAutoConfiguration.class})
class AdminUserSecurityTest {

    static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hs256!";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AdminUserService adminUserService;
    @MockitoBean
    private AdminDashboardService adminDashboardService;
    @MockitoBean
    private AnnouncementService announcementService;

    private static String bearer(Role role, long userId) {
        CommonSecurityProperties security = new CommonSecurityProperties();
        security.setJwtSecret(SECRET);
        JwtTokenProvider provider = new JwtTokenProvider(security,
                new AuthTokenProperties(Duration.ofMinutes(15), null, null), Clock.fixed(Instant.now(), ZoneOffset.UTC));
        User user = User.create("kisi@example.com", "hash", "Ad", "Soyad", role);
        ReflectionTestUtils.setField(user, "id", userId);
        return "Bearer " + provider.generate(user).value();
    }

    private static UserResponse ayse(UserStatus status) {
        return new UserResponse(7L, "ayse@example.com", "Ayşe", "Yılmaz", Role.USER, status, "TRY", null,
                Instant.parse("2026-12-01T10:00:00Z"));
    }

    @Test
    void userRole_is403_onEveryAdminEndpoint() throws Exception {
        String user = bearer(Role.USER, 7L);
        mvc.perform(get("/api/admin/users").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users/8").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/users/8/status").header("Authorization", user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BANNED\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/users/8/role").header("Authorization", user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/users/registrations").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/dashboard").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/announcements").header("Authorization", user)).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/announcements").header("Authorization", user)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"x\",\"message\":\"y\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminUserService, adminDashboardService, announcementService);
    }

    @Test
    void announcement_created201_withAdminIdFromToken() throws Exception {
        when(announcementService.create(1L, new AnnouncementRequest("Bakım", "Pazar gecesi bakım var.")))
                .thenReturn(new AnnouncementResponse(42L, "Bakım", "Pazar gecesi bakım var.", 1L, "Zeynep Kaya",
                        Instant.parse("2026-12-14T10:00:00Z")));

        mvc.perform(post("/api/admin/announcements").header("Authorization", bearer(Role.ADMIN, 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Bakım\",\"message\":\"Pazar gecesi bakım var.\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.createdByName").value("Zeynep Kaya"));
    }

    @Test
    void announcement_blankTitleAndTooLongMessage_areFieldErrors() throws Exception {
        String longMessage = "a".repeat(501);
        mvc.perform(post("/api/admin/announcements").header("Authorization", bearer(Role.ADMIN, 1L))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  \",\"message\":\"" + longMessage + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[?(@.field == 'title')]").exists())
                .andExpect(jsonPath("$.validationErrors[?(@.field == 'message')]").exists());
        verifyNoInteractions(announcementService);
    }

    @Test
    void registrations_isNotMistakenForUserId_andMonthsIsValidated() throws Exception {
        String admin = bearer(Role.ADMIN, 1L);
        when(adminDashboardService.registrations(6)).thenReturn(List.of());

        mvc.perform(get("/api/admin/users/registrations").param("months", "6").header("Authorization", admin))
                .andExpect(status().isOk());
        verify(adminDashboardService).registrations(6);
        verify(adminUserService, never()).get(any());

        mvc.perform(get("/api/admin/users/registrations").param("months", "0").header("Authorization", admin))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/admin/users/registrations").param("months", "25").header("Authorization", admin))
                .andExpect(status().isBadRequest());
    }

    @Test
    void noToken_is401() throws Exception {
        mvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
    }

    @Test
    void list_bindsFiltersAndPaging() throws Exception {
        when(adminUserService.list(any(), any())).thenReturn(
                new PageResponse<>(List.of(ayse(UserStatus.ACTIVE)), 0, 20, 1, 1, true, true));

        mvc.perform(get("/api/admin/users").header("Authorization", bearer(Role.ADMIN, 1L))
                        .param("search", "ayşe").param("role", "USER").param("status", "ACTIVE")
                        .param("registeredFrom", "2026-12-01").param("registeredTo", "2026-12-31")
                        .param("page", "0").param("size", "20").param("sort", "email,asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("ayse@example.com"))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(1));

        ArgumentCaptor<AdminUserFilter> filter = ArgumentCaptor.forClass(AdminUserFilter.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(adminUserService).list(filter.capture(), pageable.capture());
        assertThat(filter.getValue()).isEqualTo(new AdminUserFilter("ayşe", Role.USER,
                UserStatus.ACTIVE, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)));
        assertThat(pageable.getValue().getSort().getOrderFor("email")).isNotNull();
    }

    @Test
    void ban_usesAdminIdFromToken() throws Exception {
        when(adminUserService.changeStatus(1L, 7L, UserStatus.BANNED)).thenReturn(ayse(UserStatus.BANNED));

        mvc.perform(patch("/api/admin/users/7/status").header("Authorization", bearer(Role.ADMIN, 1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"BANNED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BANNED"));
    }

    @Test
    void passiveStatus_isValidationError() throws Exception {
        mvc.perform(patch("/api/admin/users/7/status").header("Authorization", bearer(Role.ADMIN, 1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"PASSIVE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verify(adminUserService, never()).changeStatus(any(), any(), any());
    }

    @Test
    void missingRole_isValidationError() throws Exception {
        mvc.perform(patch("/api/admin/users/7/role").header("Authorization", bearer(Role.ADMIN, 1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors[0].field").value("role"));
    }

    @Test
    void lastAdminRule_is422_withCode() throws Exception {
        when(adminUserService.changeRole(eq(1L), eq(1L), eq(Role.USER)))
                .thenThrow(new BusinessException(AuthErrorCode.LAST_ADMIN));

        mvc.perform(patch("/api/admin/users/1/role").header("Authorization", bearer(Role.ADMIN, 1L))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("LAST_ADMIN"));
    }
}
