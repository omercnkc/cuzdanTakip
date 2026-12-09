package com.cuzdan.auth.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cuzdan.auth.config.AuthTokenProperties;
import com.cuzdan.auth.entity.Role;
import com.cuzdan.auth.entity.User;
import com.cuzdan.common.security.CommonSecurityProperties;
import com.cuzdan.common.security.JwtClaims;
import com.cuzdan.common.security.JwtValidator;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Üretici (auth-service) ile doğrulayıcı (common-lib, gateway ve tüm servisler) aynı dili konuşuyor mu? */
class JwtTokenProviderTest {

    private static final String SECRET = "test-secret-that-is-at-least-32-bytes-long-for-hs256!";
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    private JwtTokenProvider provider(String secret) {
        CommonSecurityProperties security = new CommonSecurityProperties();
        security.setJwtSecret(secret);
        AuthTokenProperties tokens = new AuthTokenProperties(Duration.ofMinutes(15), null, null);
        return new JwtTokenProvider(security, tokens, Clock.fixed(now, ZoneOffset.UTC));
    }

    private static User user() {
        User user = User.create("ayse@example.com", "hash", "Ayşe", "Yılmaz", Role.ADMIN);
        ReflectionTestUtils.setField(user, "id", 42L);
        return user;
    }

    @Test
    void generatedToken_isAcceptedByCommonValidator() {
        JwtTokenProvider.AccessToken token = provider(SECRET).generate(user());

        JwtClaims claims = new JwtValidator(SECRET).validate(token.value());

        assertThat(claims.userId()).isEqualTo(42L);
        assertThat(claims.email()).isEqualTo("ayse@example.com");
        assertThat(claims.role()).isEqualTo("ADMIN");
        assertThat(claims.jti()).isEqualTo(token.jti());
        assertThat(claims.expiresAt()).isEqualTo(now.plus(Duration.ofMinutes(15)));
    }

    @Test
    void usesHs256EvenWithLongSecret() {
        String token = provider(SECRET.repeat(3)).generate(user()).value();

        String header = new String(Base64.getUrlDecoder().decode(token.split("\\.")[0]), StandardCharsets.UTF_8);
        assertThat(header).contains("\"alg\":\"HS256\"");
    }

    @Test
    void eachTokenHasUniqueJti() {
        JwtTokenProvider provider = provider(SECRET);

        assertThat(provider.generate(user()).jti()).isNotEqualTo(provider.generate(user()).jti());
    }

    @Test
    void tokenSignedWithOtherSecret_isRejected() {
        String token = provider(SECRET).generate(user()).value();

        assertThatThrownBy(() -> new JwtValidator("another-secret-which-is-also-32-bytes-long!!").validate(token))
                .hasMessageContaining("geçersiz");
    }

    @Test
    void shortSecret_failsFast() {
        assertThatThrownBy(() -> provider("kisa")).isInstanceOf(IllegalStateException.class);
    }
}
