package com.cuzdan.common.security;

import com.cuzdan.common.exception.CommonErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * /internal/** uç noktalarını korur: servisler arası çağrılar (Feign, job'lar, olay tüketicileri)
 * kullanıcı token'ı olmadan da çalışabilsin diye ortak bir anahtar kullanılır (plan §6.2).
 * Anahtar doğruysa istek ROLE_INTERNAL ile kimliklendirilir.
 */
public class InternalApiKeyFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Internal-Api-Key";
    public static final String ROLE_INTERNAL = "ROLE_INTERNAL";

    private final byte[] expectedKey;
    private final SecurityErrorWriter errorWriter;

    public InternalApiKeyFilter(String internalApiKey, SecurityErrorWriter errorWriter) {
        this.expectedKey = internalApiKey.getBytes(StandardCharsets.UTF_8);
        this.errorWriter = errorWriter;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/internal/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        // Sabit süreli karşılaştırma: anahtar karakter karakter tahmin edilemesin
        if (provided == null || !MessageDigest.isEqual(expectedKey, provided.getBytes(StandardCharsets.UTF_8))) {
            errorWriter.write(request, response, CommonErrorCode.INTERNAL_API_KEY_INVALID);
            return;
        }
        var authentication = new UsernamePasswordAuthenticationToken("internal-service", null,
                List.of(new SimpleGrantedAuthority(ROLE_INTERNAL)));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        chain.doFilter(request, response);
    }
}
