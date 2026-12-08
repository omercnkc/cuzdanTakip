package com.cuzdan.common.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Giriş yapmış kullanıcı. JwtAuthenticationFilter bunu SecurityContext'e principal olarak koyar.
 * Kullanım: {@code CurrentUser.currentId()} ya da controller'da {@code @AuthenticationPrincipal CurrentUser user}.
 */
public record CurrentUser(Long id, String email, String role) {

    public boolean isAdmin() {
        return CurrentUserRoles.ADMIN.equals(role);
    }

    /** @throws IllegalStateException kullanıcı girişi yoksa (ör. /internal çağrısı veya job içinden) */
    public static CurrentUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof CurrentUser user) {
            return user;
        }
        throw new IllegalStateException("Bu bağlamda giriş yapmış kullanıcı yok");
    }

    public static Long currentId() {
        return current().id();
    }
}
