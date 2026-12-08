package com.cuzdan.common.security;

import java.time.Instant;

/** Doğrulanmış bir access token'ın içeriği. */
public record JwtClaims(Long userId, String email, String role, String jti, Instant expiresAt) {
}
