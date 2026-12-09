package com.cuzdan.auth.dto.response;

/**
 * POST /api/auth/login ve /refresh yanıtı (plan §8.1). Refresh token gövdede değil,
 * HttpOnly cookie olarak döner (JavaScript erişemesin diye).
 *
 * @param expiresIn access token'ın kalan ömrü, saniye
 */
public record LoginResponse(String accessToken, long expiresIn, UserResponse user) {
}
