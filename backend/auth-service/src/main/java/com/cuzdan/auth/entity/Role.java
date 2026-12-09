package com.cuzdan.auth.entity;

/**
 * Sistem rolü. Adları JWT "role" claim'ine aynen yazılır; token'ı doğrulayan gateway ve servisler
 * common-lib'deki CurrentUserRoles sabitlerini bekler (RoleTest bu uyumu kontrol eder).
 */
public enum Role {
    USER,
    ADMIN
}
