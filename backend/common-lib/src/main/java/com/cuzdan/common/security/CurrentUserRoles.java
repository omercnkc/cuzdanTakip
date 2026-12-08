package com.cuzdan.common.security;

/**
 * Rol adları. CurrentUser Spring Security'ye bağlı olduğu için, Security içermeyen gateway
 * bu sabitleri buradan kullanır. Token'daki "role" claim'i bu değerlerden biridir.
 */
public final class CurrentUserRoles {

    public static final String USER = "USER";
    public static final String ADMIN = "ADMIN";

    private CurrentUserRoles() {
    }
}
