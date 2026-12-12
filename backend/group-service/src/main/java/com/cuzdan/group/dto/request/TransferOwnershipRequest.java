package com.cuzdan.group.dto.request;

import jakarta.validation.constraints.NotNull;

/** PATCH /api/groups/{id}/owner. */
public record TransferOwnershipRequest(
        @NotNull(message = "Yeni sahip seçilmeli")
        Long newOwnerId) {
}
