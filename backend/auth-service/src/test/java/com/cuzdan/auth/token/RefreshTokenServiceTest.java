package com.cuzdan.auth.token;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.config.AuthTokenProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class RefreshTokenServiceTest {

    private static final String TOKEN = "11111111-1111-1111-1111-111111111111";
    private static final String KEY = "auth:refresh:" + TOKEN;

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    @SuppressWarnings("unchecked")
    private final SetOperations<String, String> sets = mock(SetOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final RefreshTokenService service =
            new RefreshTokenService(redis, new AuthTokenProperties(null, Duration.ofDays(7), null));

    RefreshTokenServiceTest() {
        when(redis.opsForValue()).thenReturn(values);
        when(redis.opsForSet()).thenReturn(sets);
    }

    @Test
    void create_storesTokenWithTtl_andAddsToUserSet() {
        String token = service.create(7L);

        verify(values).set("auth:refresh:" + token, "7", Duration.ofDays(7));
        verify(sets).add("auth:user-refresh:7", token);
        verify(redis).expire("auth:user-refresh:7", Duration.ofDays(7));
    }

    @Test
    void consume_usesAtomicGetAndDelete() {
        when(values.getAndDelete(KEY)).thenReturn("7");

        assertThat(service.consume(TOKEN)).contains(7L);
        verify(sets).remove("auth:user-refresh:7", TOKEN);
    }

    @Test
    void consume_secondTime_isEmpty() {
        when(values.getAndDelete(KEY)).thenReturn(null);

        assertThat(service.consume(TOKEN)).isEmpty();
    }

    @Test
    void consume_malformedToken_neverTouchesRedis() {
        assertThat(service.consume("auth:*")).isEmpty();
        assertThat(service.consume(null)).isEmpty();
        assertThat(service.consume("")).isEmpty();
        verifyNoInteractions(values);
    }

    @Test
    void revoke_deletesOnlyOwnToken() {
        when(values.get(KEY)).thenReturn("7");

        service.revoke(TOKEN, 7L);

        verify(redis).delete(KEY);
        verify(sets).remove("auth:user-refresh:7", TOKEN);
    }

    @Test
    void revokeAll_deletesEveryTokenOfUserAndTheSet() {
        when(sets.members("auth:user-refresh:7")).thenReturn(java.util.Set.of(TOKEN));

        service.revokeAll(7L);

        verify(redis).delete(java.util.List.of(KEY));
        verify(redis).delete("auth:user-refresh:7");
    }

    @Test
    void revoke_otherUsersToken_isIgnored() {
        when(values.get(KEY)).thenReturn("8");

        service.revoke(TOKEN, 7L);

        verify(redis, never()).delete(anyString());
    }
}
