package com.cuzdan.auth.dto.request;

import com.cuzdan.auth.entity.Role;
import jakarta.validation.constraints.NotNull;

/** PATCH /api/admin/users/{id}/role. */
public record UpdateUserRoleRequest(@NotNull(message = "role zorunludur") Role role) {
}
