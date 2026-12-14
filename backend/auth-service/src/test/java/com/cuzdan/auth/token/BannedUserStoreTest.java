package com.cuzdan.auth.token;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.config.AuthTokenProperties;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class BannedUserStoreTest {

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final BannedUserStore store =
            new BannedUserStore(redis, new AuthTokenProperties(Duration.ofMinutes(15), null, null));

    BannedUserStoreTest() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void ban_keepsMarkOnlyAsLongAsAnAccessTokenLives() {
        store.ban(7L);

        verify(values).set("auth:banned:7", "1", Duration.ofMinutes(15));
    }

    @Test
    void unban_deletesMark() {
        store.unban(7L);

        verify(redis).delete("auth:banned:7");
    }
}
