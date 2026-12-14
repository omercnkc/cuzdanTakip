package com.cuzdan.auth.dto.request;

import com.cuzdan.auth.entity.UserStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

/**
 * PATCH /api/admin/users/{id}/status. Admin yalnızca engeller ya da engeli kaldırır: PASSIVE, kullanıcının kendi
 * hesap kapatmasıdır ve admin tarafından verilemez.
 */
public record UpdateUserStatusRequest(@NotNull(message = "status zorunludur") UserStatus status) {

    @AssertTrue(message = "status yalnızca ACTIVE veya BANNED olabilir")
    public boolean isAdminSettable() {
        return status == null || status == UserStatus.ACTIVE || status == UserStatus.BANNED;
    }
}
