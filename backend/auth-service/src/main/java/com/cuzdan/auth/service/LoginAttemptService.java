package com.cuzdan.auth.service;

import com.cuzdan.auth.config.LoginAttemptProperties;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.common.exception.BaseException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Service;

/**
 * Hatalı giriş sayacı (Faz 1.5). Anahtar: {@code auth:login-attempts:{email}} (normalleştirilmiş e-posta).
 * Sayaç kayıtlı olmayan e-postalar için de tutulur; böylece kilit mesajı e-postanın varlığını sızdırmaz.
 * Redis, login'in DB transaction'ına dahil değildir: login hata fırlatsa da artan sayaç geri alınmaz.
 */
@Slf4j
@Service
public class LoginAttemptService {

    static final String KEY_PREFIX = "auth:login-attempts:";

    /**
     * INCR + süre ayarı tek atomik adımda. Ayrı komutlar olsaydı, ikisinin arasında servis çökerse
     * anahtar TTL'siz kalır ve hesap kalıcı olarak kilitlenirdi.
     * İlk hatada pencere başlar; sınıra ulaşılan hatada süre kilit süresine uzatılır
     * (yoksa pencerenin son dakikasındaki 5. hata yalnızca 1 dakikalık kilit doğururdu).
     */
    private static final RedisScript<Long> RECORD_FAILURE = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then
                redis.call('PEXPIRE', KEYS[1], ARGV[1])
            end
            if count == tonumber(ARGV[3]) then
                redis.call('PEXPIRE', KEYS[1], ARGV[2])
            end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final LoginAttemptProperties properties;

    public LoginAttemptService(StringRedisTemplate redis, LoginAttemptProperties properties) {
        this.redis = redis;
        this.properties = properties;
    }

    /** Kilitliyse 423 AUTH_ACCOUNT_LOCKED fırlatır. Şifre kontrolünden ÖNCE çağrılmalıdır. */
    public void checkNotLocked(String email) {
        String key = key(email);
        String value = redis.opsForValue().get(key);
        if (value == null || Long.parseLong(value) < properties.maxAttempts()) {
            return;
        }
        Long secondsLeft = redis.getExpire(key, TimeUnit.SECONDS);
        throw new BaseException(AuthErrorCode.AUTH_ACCOUNT_LOCKED, minutesLeft(secondsLeft));
    }

    /** Hatalı denemeyi sayar; sınıra ulaşıldıysa true döner. */
    public boolean recordFailure(String email) {
        Long count = redis.execute(RECORD_FAILURE, List.of(key(email)),
                String.valueOf(properties.window().toMillis()),
                String.valueOf(properties.lockDuration().toMillis()),
                String.valueOf(properties.maxAttempts()));
        boolean locked = count != null && count >= properties.maxAttempts();
        if (locked) {
            log.warn("Hesap geçici olarak kilitlendi: {} hatalı giriş denemesi", count);
        }
        return locked;
    }

    /** Başarılı girişte sayaç sıfırlanır. */
    public void reset(String email) {
        redis.delete(key(email));
    }

    /** Kullanıcıya "en az 1 dakika" gösterilir; 30 sn kaldıysa "0 dakika" yazmak kafa karıştırır. */
    static long minutesLeft(Long secondsLeft) {
        if (secondsLeft == null || secondsLeft <= 0) {
            return 1;
        }
        return Math.max(1, (secondsLeft + 59) / 60);
    }

    private static String key(String normalizedEmail) {
        return KEY_PREFIX + normalizedEmail;
    }
}
