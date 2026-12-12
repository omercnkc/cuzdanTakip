package com.cuzdan.group.service;

import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.RemoteServiceException;
import com.cuzdan.common.exception.ServiceUnavailableException;
import com.cuzdan.group.client.AuthUserClient;
import com.cuzdan.group.client.AuthUserSummary;
import com.cuzdan.group.config.AuthClientConfig;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * auth-service'e dayanıklı erişim (plan §5.1 S1, S2). Her çağrı şu katmanlardan geçer:
 * <pre>
 *   Retry( CircuitBreaker( Feign isteği — 2 sn zaman aşımı ) )
 * </pre>
 * Retry dışta: her deneme devre kesiciye ayrı ayrı yazılır, devre açıksa ikinci deneme hiç yapılmaz.
 * Hatalar istemciye ham Feign istisnası olarak sızmaz; her metot planın fallback davranışını uygular.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthUserService {

    /** auth-service /batch sınırı. */
    static final int BATCH_SIZE = 100;

    private final AuthUserClient client;
    private final UserInfoCache cache;
    private final CircuitBreaker authServiceCircuitBreaker;
    private final Retry authServiceRetry;

    /**
     * S1 – e-posta ile kullanıcı. Kayıtlı değilse boş. auth-service ulaşılamazsa da boş döner (fallback): davet yine
     * oluşturulur, {@code invitee_user_id = null} kalır ve kullanıcı kayıt olunca e-postadan eşleşir (5.5).
     */
    public Optional<AuthUserSummary> findByEmail(String email) {
        try {
            AuthUserSummary user = call(() -> client.findByEmail(email));
            cache.putAll(List.of(user));
            return Optional.of(user);
        } catch (RuntimeException ex) {
            if (ex instanceof RemoteServiceException remote && remote.getHttpStatus() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            if (isUnavailable(ex)) {
                log.warn("S1 fallback: auth-service'e ulaşılamadı, e-posta kayıtsız sayılıyor ({})",
                        ex.getClass().getSimpleName());
                return Optional.empty();
            }
            throw ex;
        }
    }

    /**
     * S2 – kullanıcı özetleri (id → özet, istenen sırayla). Önce Redis; eksikler auth-service'ten 100'erli
     * gruplarla alınıp cache'e yazılır. auth-service ulaşılamazsa ve cache'te olmayan id varsa 503
     * SERVICE_UNAVAILABLE (fallback: cache'teki veri; yoksa 503). auth-service'te olmayan id sonuçta yer almaz.
     */
    public Map<Long, AuthUserSummary> findByIds(Collection<Long> ids) {
        List<Long> distinct = ids.stream().distinct().toList();
        Map<Long, AuthUserSummary> cached = cache.getAll(distinct);
        List<Long> missing = distinct.stream().filter(id -> !cached.containsKey(id)).toList();

        Map<Long, AuthUserSummary> fetched = new LinkedHashMap<>();
        for (List<Long> chunk : UserInfoCache.chunks(missing, BATCH_SIZE)) {
            List<AuthUserSummary> users = fetchBatch(chunk);
            users.forEach(user -> fetched.put(user.id(), user));
            cache.putAll(users);
        }

        Map<Long, AuthUserSummary> result = new LinkedHashMap<>();
        for (Long id : distinct) {
            AuthUserSummary user = cached.containsKey(id) ? cached.get(id) : fetched.get(id);
            if (user != null) {
                result.put(id, user);
            }
        }
        return result;
    }

    public void evict(Long userId) {
        cache.evict(userId);
    }

    private List<AuthUserSummary> fetchBatch(List<Long> ids) {
        try {
            return call(() -> client.findByIds(ids));
        } catch (RuntimeException ex) {
            if (isUnavailable(ex)) {
                log.warn("S2 fallback: auth-service'e ulaşılamadı, cache'te olmayan {} kullanıcı var ({})",
                        ids.size(), ex.getClass().getSimpleName());
                throw new ServiceUnavailableException(CommonErrorCode.SERVICE_UNAVAILABLE, ex);
            }
            throw ex;
        }
    }

    /** Devre açık (çağrı hiç yapılmadı) ya da denemeler geçici hatayla bitti. */
    private static boolean isUnavailable(RuntimeException ex) {
        return ex instanceof CallNotPermittedException || AuthClientConfig.isTransient(ex);
    }

    /** Retry dışta, devre kesici içte. */
    private <T> T call(Supplier<T> request) {
        Supplier<T> guarded = CircuitBreaker.decorateSupplier(authServiceCircuitBreaker, request);
        return Retry.decorateSupplier(authServiceRetry, guarded).get();
    }
}
