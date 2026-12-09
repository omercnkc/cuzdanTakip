package com.cuzdan.auth.entity;

public enum UserStatus {
    /** Normal hesap. */
    ACTIVE,
    /** Hesabını kapatmış kullanıcı (Faz 5). Giriş yapamaz, verisi korunur. */
    PASSIVE,
    /** Admin tarafından engellenmiş kullanıcı. Giriş yapamaz (USER_BANNED). */
    BANNED
}
