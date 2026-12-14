package com.cuzdan.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cuzdan.auth.support.AbstractIntegrationTest;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Oturumun tam yaşam döngüsü gerçek MySQL ve Redis ile, HTTP üzerinden (8.5): kayıt → giriş → refresh
 * döndürme → çıkış. Servis katmanı birim testlerle sınanıyordu; burada controller, cookie başlıkları,
 * JWT filtresinin Redis kara listesine bakması ve refresh token'ın tek kullanımlık olması birlikte doğrulanır.
 */
class AuthSessionFlowIntegrationTest extends AbstractIntegrationTest {

    private static final String COOKIE = "refreshToken";

    private static String json(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private static String field(String json, String name) {
        var matcher = java.util.regex.Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(json);
        assertThat(matcher.find()).as(name + " alanı").isTrue();
        return matcher.group(1);
    }

    private MvcResult register(String email) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"firstName":"Ayşe","lastName":"Yılmaz","email":"%s","password":"%s"}"""
                                .formatted(email, PASSWORD)))
                .andReturn();
    }

    private MvcResult login(String email) throws Exception {
        return mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
    }

    @Test
    void register_createsUserWithHashedPassword_andRejectsSameEmailInAnyCase() throws Exception {
        MvcResult created = register("Ayse@Example.com");

        assertThat(created.getResponse().getStatus()).isEqualTo(201);
        assertThat(json(created)).contains("\"email\":\"ayse@example.com\"").doesNotContain(PASSWORD)
                .doesNotContain("password");
        String stored = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = 'ayse@example.com'",
                String.class);
        assertThat(stored).isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, stored)).isTrue();

        MvcResult duplicate = register("AYSE@example.COM");
        assertThat(duplicate.getResponse().getStatus()).isEqualTo(409);
        assertThat(json(duplicate)).contains("\"code\":\"USER_EMAIL_EXISTS\"");
    }

    @Test
    void login_setsHardenedRefreshCookie_andTokenOpensProtectedEndpoint() throws Exception {
        register("ayse@example.com");

        MvcResult login = login("ayse@example.com");

        String setCookie = login.getResponse().getHeader(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith(COOKIE + "=").contains("HttpOnly", "Secure", "SameSite=Strict",
                "Path=/api/auth");
        String access = field(json(login), "accessToken");
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + access))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ayse@example.com"));
    }

    @Test
    void refresh_rotatesToken_andOldTokenCannotBeReused() throws Exception {
        register("ayse@example.com");
        String first = login("ayse@example.com").getResponse().getCookie(COOKIE).getValue();

        MvcResult rotated = mvc.perform(post("/api/auth/refresh").cookie(new Cookie(COOKIE, first)))
                .andExpect(status().isOk())
                .andReturn();
        String second = rotated.getResponse().getCookie(COOKIE).getValue();
        assertThat(second).isNotBlank().isNotEqualTo(first);
        assertThat(field(json(rotated), "accessToken")).isNotBlank();

        // Çalınmış eski token ikinci kez kullanılamaz
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(COOKIE, first)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REFRESH_TOKEN_INVALID"));
        // Cookie hiç yoksa da aynı yanıt
        mvc.perform(post("/api/auth/refresh"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_REFRESH_TOKEN_INVALID"));
    }

    @Test
    void logout_revokesAccessToken_deletesRefreshToken_andClearsCookie() throws Exception {
        register("ayse@example.com");
        MvcResult login = login("ayse@example.com");
        String access = field(json(login), "accessToken");
        String refresh = login.getResponse().getCookie(COOKIE).getValue();

        MvcResult logout = mvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer " + access)
                        .cookie(new Cookie(COOKIE, refresh)))
                .andExpect(status().isNoContent())
                .andReturn();

        assertThat(logout.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .startsWith(COOKIE + "=;").contains("Max-Age=0", "Path=/api/auth");
        // Süresi dolmamış access token artık kabul edilmez (Redis kara listesi)
        mvc.perform(get("/api/users/me").header("Authorization", "Bearer " + access))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("AUTH_TOKEN_REVOKED"));
        // Refresh token da silindi: oturum yenilenemez
        mvc.perform(post("/api/auth/refresh").cookie(new Cookie(COOKIE, refresh)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logout_withoutToken_isRejected() throws Exception {
        mvc.perform(post("/api/auth/logout"))
                .andExpect(status().isUnauthorized());
    }
}
