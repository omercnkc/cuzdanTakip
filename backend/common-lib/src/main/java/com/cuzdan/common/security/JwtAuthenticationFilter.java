package com.cuzdan.common.security;

import com.cuzdan.common.exception.CommonErrorCode;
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
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authorization: Bearer token'ını doğrular ve kullanıcıyı SecurityContext'e koyar.
 * Token yoksa dokunmaz (açık yollar çalışsın; korumalı yollar için 401'i Security'nin entry point'i döner).
 * Token VAR ama geçersizse isteği hemen 401 ile keser; açık yollarda ise isteği anonim olarak geçirir.
 * Neden: frontend her isteğe Bearer ekler. Access token'ın süresi dolduğunda yapılan /api/auth/refresh
 * isteği de süresi dolmuş token'ı taşır; burada 401 dönülürse token hiçbir zaman yenilenemez.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final JwtValidator jwtValidator;
    private final SecurityErrorWriter errorWriter;
    private final List<String> publicPaths;
    /** Opsiyonel: null ise iptal (kara liste) kontrolü yapılmaz. */
    private final TokenRevocationChecker revocationChecker;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public JwtAuthenticationFilter(JwtValidator jwtValidator, SecurityErrorWriter errorWriter) {
        this(jwtValidator, errorWriter, List.of(), null);
    }

    /**
     * @param publicPaths       Ant desenleri (CommonSecurityProperties.allPublicPaths)
     * @param revocationChecker servis TokenRevocationChecker bean'i tanımladıysa o, yoksa null
     */
    public JwtAuthenticationFilter(JwtValidator jwtValidator, SecurityErrorWriter errorWriter,
                                   List<String> publicPaths, TokenRevocationChecker revocationChecker) {
        this.jwtValidator = jwtValidator;
        this.errorWriter = errorWriter;
        this.publicPaths = List.copyOf(publicPaths);
        this.revocationChecker = revocationChecker;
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
            if (revocationChecker != null && claims.jti() != null && revocationChecker.isRevoked(claims.jti())) {
                throw new UnauthorizedException(CommonErrorCode.AUTH_TOKEN_REVOKED);
            }
        } catch (UnauthorizedException ex) {
            SecurityContextHolder.clearContext();
            if (isPublicPath(request)) {
                chain.doFilter(request, response); // açık yol: token'sız gelmiş gibi devam
            } else {
                errorWriter.write(request, response, ex.getErrorCode());
            }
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

    private boolean isPublicPath(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return publicPaths.stream().anyMatch(pattern -> pathMatcher.match(pattern, path));
    }
}
