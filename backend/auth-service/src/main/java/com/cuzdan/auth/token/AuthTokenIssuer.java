package com.cuzdan.auth.token;

import com.cuzdan.auth.dto.response.LoginResponse;
import com.cuzdan.auth.entity.User;
import com.cuzdan.auth.mapper.UserMapper;
import com.cuzdan.auth.service.LoginResult;
import org.springframework.stereotype.Component;

/** Yeni access + refresh token çifti üretir. Login, refresh ve şifre değiştirme aynı yolu kullanır. */
@Component
public class AuthTokenIssuer {

    private final JwtTokenProvider jwtTokenProvider;
    private final RefreshTokenService refreshTokenService;
    private final UserMapper userMapper;

    public AuthTokenIssuer(JwtTokenProvider jwtTokenProvider, RefreshTokenService refreshTokenService,
                           UserMapper userMapper) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.refreshTokenService = refreshTokenService;
        this.userMapper = userMapper;
    }

    public LoginResult issue(User user) {
        JwtTokenProvider.AccessToken accessToken = jwtTokenProvider.generate(user);
        String refreshToken = refreshTokenService.create(user.getId());
        LoginResponse response = new LoginResponse(
                accessToken.value(), jwtTokenProvider.ttlSeconds(), userMapper.toResponse(user));
        return new LoginResult(response, refreshToken);
    }
}
