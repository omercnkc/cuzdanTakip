package com.cuzdan.budget.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.budget.dto.response.AdminCategoryResponse;
import com.cuzdan.budget.dto.response.CategoryDeleteResponse;
import com.cuzdan.budget.entity.TransactionType;
import com.cuzdan.budget.service.AdminCategoryService;
import com.cuzdan.common.autoconfigure.CommonJwtAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonSecurityAutoConfiguration;
import com.cuzdan.common.autoconfigure.CommonWebAutoConfiguration;
import com.cuzdan.common.security.JwtClaimNames;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Admin kategori uç noktalarının yetki testleri (Faz 2.6): gerçek SecurityFilterChain (common-lib),
 * gerçek controller ve @PreAuthorize; servis mock. Token'lar auth-service'in ürettiği claim'lerle elle imzalanır.
 */
@WebMvcTest(controllers = AdminCategoryController.class,
        properties = {
                "cuzdan.security.jwt-secret=" + AdminCategorySecurityTest.SECRET,
                "cuzdan.security.internal-api-key=test-internal-key",
                "eureka.client.enabled=false"
        })
@ImportAutoConfiguration({CommonJwtAutoConfiguration.class, CommonWebAutoConfiguration.class,
        CommonSecurityAutoConfiguration.class})
class AdminCategorySecurityTest {

    static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hs256!";

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AdminCategoryService adminCategoryService;

    private static String bearer(long userId, String role) {
        Instant now = Instant.now();
        String jwt = Jwts.builder()
                .subject(String.valueOf(userId))
                .claim(JwtClaimNames.EMAIL, "kisi" + userId + "@example.com")
                .claim(JwtClaimNames.ROLE, role)
                .id("jti-" + userId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(15))))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8)))
                .compact();
        return "Bearer " + jwt;
    }

    @Test
    void tokensiz401() throws Exception {
        mvc.perform(get("/api/admin/categories"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(adminCategoryService);
    }

    @Test
    void userRolu403_okumaVeYazmaIcin() throws Exception {
        String user = bearer(7L, "USER");

        mvc.perform(get("/api/admin/categories").header("Authorization", user))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        mvc.perform(post("/api/admin/categories").header("Authorization", user)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Eğitim\",\"type\":\"EXPENSE\",\"icon\":\"bi-book\",\"color\":\"#0EA5E9\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/categories/4").header("Authorization", user))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminCategoryService);
    }

    @Test
    void adminListeyiGorur() throws Exception {
        when(adminCategoryService.list(TransactionType.EXPENSE)).thenReturn(List.of(
                new AdminCategoryResponse(11L, "GROUP_EXPENSE", "Grup Harcaması", TransactionType.EXPENSE,
                        "bi-people", "#14B8A6", true, false)));

        mvc.perform(get("/api/admin/categories").param("type", "EXPENSE").header("Authorization", bearer(1L, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("GROUP_EXPENSE"))
                .andExpect(jsonPath("$[0].deletable").value(false));
    }

    @Test
    void adminSilerkenKendiIdsiServiseGecer() throws Exception {
        when(adminCategoryService.delete(1L, 30L)).thenReturn(CategoryDeleteResponse.deleted(30L));

        mvc.perform(delete("/api/admin/categories/30").header("Authorization", bearer(1L, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result").value("DELETED"));
        verify(adminCategoryService).delete(eq(1L), eq(30L));
    }

    @Test
    void adminGecersizIstekte400VeServisCagrilmaz() throws Exception {
        mvc.perform(post("/api/admin/categories").header("Authorization", bearer(1L, "ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"type\":\"EXPENSE\",\"icon\":\"bi-book\",\"color\":\"kirmizi\"}"))
                .andExpect(status().isBadRequest());
        verify(adminCategoryService, never()).create(any(), any());
    }
}
