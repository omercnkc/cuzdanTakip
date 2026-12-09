package com.cuzdan.auth.token;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class TokenBlacklistServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-09T10:00:00Z");

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final TokenBlacklistService service = new TokenBlacklistService(redis, Clock.fixed(NOW, ZoneOffset.UTC));

    TokenBlacklistServiceTest() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void blacklist_keepsEntryOnlyForRemainingLifetime() {
        service.blacklist("jti-1", NOW.plusSeconds(420));

        verify(values).set("auth:blacklist:jti-1", "1", Duration.ofSeconds(420));
    }

    @Test
    void blacklist_alreadyExpiredToken_isSkipped() {
        service.blacklist("jti-1", NOW.minusSeconds(1));
        service.blacklist("jti-1", NOW);

        verifyNoInteractions(values);
    }
}
