package com.cuzdan.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.json.JsonMapper;

/**
 * /internal/** yalnızca doğru servis anahtarıyla açılır (plan §6.2). Servislerin entegrasyon testleri
 * doğru anahtarlı yolu çalıştırır; yanlış/eksik anahtar ve kapsam sınırı burada birim olarak sabitlenir.
 */
class InternalApiKeyFilterTest {

    private static final String KEY = "test-internal-key";

    private final InternalApiKeyFilter filter =
            new InternalApiKeyFilter(KEY, new SecurityErrorWriter(JsonMapper.builder().build()));

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest request(String path, String key) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (key != null) {
            request.addHeader(InternalApiKeyFilter.HEADER, key);
        }
        return request;
    }

    @Test
    void correctKey_authenticatesAsInternalService() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request("/internal/users/batch", KEY), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).as("zincir devam etmeli").isNotNull();
        var auth = SecurityContextHolder.getContext().getAuthentication();
        assertThat(auth.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly(InternalApiKeyFilter.ROLE_INTERNAL);
    }

    @ParameterizedTest(name = "anahtar = \"{0}\"")
    @NullSource
    @ValueSource(strings = {"", "wrong-key", "test-internal-ke", "test-internal-key ", "TEST-INTERNAL-KEY"})
    void missingOrWrongKey_returns401WithStandardBody(String key) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("/internal/stats", key), response, chain);

        assertThat(chain.getRequest()).as("zincir durmalı").isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("\"code\":\"INTERNAL_API_KEY_INVALID\"");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void publicPaths_areNotTouched_evenWithAKey() throws Exception {
        MockFilterChain chain = new MockFilterChain();

        // Anahtar /api/** yollarında yetki vermez: ROLE_INTERNAL yalnızca /internal/** için
        filter.doFilter(request("/api/users/me", KEY), new MockHttpServletResponse(), chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void lookalikePrefix_isNotInternal() throws Exception {
        MockFilterChain chain = new MockFilterChain();
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request("/internalx/data", null), response, chain);

        assertThat(chain.getRequest()).as("filtre /internal/ önekiyle sınırlı").isNotNull();
    }
}
