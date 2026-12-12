package com.cuzdan.group.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/groups/{id}/invitations. */
public record InvitationRequest(
        @NotBlank(message = "E-posta boş olamaz")
        @Email(message = "Geçerli bir e-posta adresi giriniz")
        @Size(max = 255, message = "E-posta en fazla 255 karakter olabilir")
        String email) {

    /** Doğrulamadan önce: " Ali@X.com " yapıştırılınca @Email boşluk yüzünden reddetmesin. */
    public InvitationRequest {
        email = email == null ? null : email.strip();
    }
}
