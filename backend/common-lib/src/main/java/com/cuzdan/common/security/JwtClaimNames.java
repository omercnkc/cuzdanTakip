package com.cuzdan.common.security;

/** Token'ı üreten (auth-service) ve doğrulayan taraflar (gateway, servisler) aynı claim adlarını kullanır. */
public final class JwtClaimNames {

    /** Standart "sub" claim'i: kullanıcı id'si. */
    public static final String EMAIL = "email";
    public static final String ROLE = "role";

    private JwtClaimNames() {
    }
}
