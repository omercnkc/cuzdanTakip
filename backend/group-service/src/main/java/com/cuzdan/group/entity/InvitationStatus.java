package com.cuzdan.group.entity;

/** Davet durumu. PENDING dışındakiler son durumdur; CANCELLED: OWNER geri çekti. */
public enum InvitationStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    EXPIRED,
    CANCELLED
}
