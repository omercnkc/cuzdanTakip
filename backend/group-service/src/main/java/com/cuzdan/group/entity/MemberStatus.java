package com.cuzdan.group.entity;

/** Üyelik durumu. LEFT: ayrıldı ya da çıkarıldı; USER_PASSIVE: hesabını kapattı. İkisinde de geçmiş harcamalarda adı görünür. */
public enum MemberStatus {
    ACTIVE,
    LEFT,
    USER_PASSIVE
}
