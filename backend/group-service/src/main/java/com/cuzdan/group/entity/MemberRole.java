package com.cuzdan.group.entity;

/** Grup rolü (her grupta ayrı; JWT'de taşınmaz, her istekte veritabanından okunur). Grupta tek aktif OWNER. */
public enum MemberRole {
    OWNER,
    MEMBER
}
