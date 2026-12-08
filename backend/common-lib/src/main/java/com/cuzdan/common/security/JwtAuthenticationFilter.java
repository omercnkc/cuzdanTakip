package com.cuzdan.common.security;

import com.cuzdan.common.exception.UnauthorizedException;
import com.cuzdan.common.web.CorrelationIds;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authorization: Bearer token'ını doğrular ve kullanıcıyı SecurityContext'e koyar.
 * Token yoksa dokunmaz (açık yollar çalışsın; korumalı yollar için 401'i Security'nin entry point'i döner).
 * Token VAR ama geçersizse isteği hemen 401 ile keser.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final JwtValidator jwtValidator;
    private final SecurityErrorWriter errorWriter;

    public JwtAuthenticationFilter(JwtValidator jwtValidator, SecurityErrorWriter errorWriter) {
        this.jwtValidator = jwtValidator;
        this.errorWriter = errorWriter;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith(BEARER)) {
            chain.doFilter(request, response);
            return;
        }
        JwtClaims claims;
        try {
            claims = jwtValidator.validate(header.substring(BEARER.length()).trim());
        } catch (UnauthorizedException ex) {
            SecurityContextHolder.clearContext();
            errorWriter.write(request, response, ex.getErrorCode());
            return;
        }

        CurrentUser user = new CurrentUser(claims.userId(), claims.email(), claims.role());
        var authentication = new UsernamePasswordAuthenticationToken(user, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + claims.role())));
        SecurityContextHolder.getContext().setAuthentication(authentication);
        MDC.put(CorrelationIds.MDC_USER_ID, String.valueOf(claims.userId()));
        try {
            chain.doFilter(request, response);
        } finally {
            MDC.remove(CorrelationIds.MDC_USER_ID);
        }
    }
}
