package com.cuzdan.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cuzdan.auth.config.LoginAttemptProperties;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.common.exception.BaseException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

/** Redis'in kendisi mock'lanır; Lua betiğinin gerçek davranışı canlı Redis ile elle denenir. */
class LoginAttemptServiceTest {

    private static final String KEY = "auth:login-attempts:ayse@example.com";

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final LoginAttemptService service = new LoginAttemptService(redis,
            new LoginAttemptProperties(5, Duration.ofMinutes(15), Duration.ofMinutes(15)));

    LoginAttemptServiceTest() {
        when(redis.opsForValue()).thenReturn(values);
    }

    @Test
    void notLocked_whenNoCounter() {
        assertThatCode(() -> service.checkNotLocked("ayse@example.com")).doesNotThrowAnyException();
    }

    @Test
    void notLocked_belowLimit() {
        when(values.get(KEY)).thenReturn("4");

        assertThatCode(() -> service.checkNotLocked("ayse@example.com")).doesNotThrowAnyException();
    }

    @Test
    void locked_atLimit_withRemainingMinutes() {
        when(values.get(KEY)).thenReturn("5");
        when(redis.getExpire(KEY, TimeUnit.SECONDS)).thenReturn(601L); // 10 dk 1 sn → 11 dk

        assertThatThrownBy(() -> service.checkNotLocked("ayse@example.com"))
                .isInstanceOf(BaseException.class)
                .hasMessageContaining("11 dakika")
                .extracting(ex -> ((BaseException) ex).getErrorCode())
                .isEqualTo(AuthErrorCode.AUTH_ACCOUNT_LOCKED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordFailure_passesWindowLockAndLimitToScript() {
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenReturn(5L);

        boolean locked = service.recordFailure("ayse@example.com");

        assertThat(locked).isTrue();
        verify(redis).execute(any(RedisScript.class), eq(List.of(KEY)), eq("900000"), eq("900000"), eq("5"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void recordFailure_belowLimit_isNotLocked() {
        when(redis.execute(any(RedisScript.class), anyList(), any(), any(), any())).thenReturn(2L);

        assertThat(service.recordFailure("ayse@example.com")).isFalse();
    }

    @Test
    void reset_deletesCounter() {
        service.reset("ayse@example.com");

        verify(redis).delete(KEY);
    }

    @Test
    void minutesLeft_neverShowsZero() {
        assertThat(LoginAttemptService.minutesLeft(30L)).isEqualTo(1);
        assertThat(LoginAttemptService.minutesLeft(60L)).isEqualTo(1);
        assertThat(LoginAttemptService.minutesLeft(61L)).isEqualTo(2);
        assertThat(LoginAttemptService.minutesLeft(-2L)).isEqualTo(1); // anahtar az önce silindi
        assertThat(LoginAttemptService.minutesLeft(null)).isEqualTo(1);
    }
}
