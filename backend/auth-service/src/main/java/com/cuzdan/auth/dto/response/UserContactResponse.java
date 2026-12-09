package com.cuzdan.auth.dto.response;

/** E-posta bildirimi için iletişim bilgisi: /internal/users/{id}/contact (plan §5.1 S4). */
public record UserContactResponse(String email, String firstName) {
}
