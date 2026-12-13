package com.cuzdan.budget.service;

import com.cuzdan.budget.client.GroupBalanceClient;
import com.cuzdan.budget.client.GroupBalanceSummary;
import com.cuzdan.budget.config.GroupClientConfig;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Dashboard'daki grup borç/alacak kartı (plan §5.1 S3). Çağrı şu katmanlardan geçer:
 * <pre>
 *   Retry( CircuitBreaker( Feign isteği — 2 sn zaman aşımı ) )
 * </pre>
 * Fallback: ne olursa olsun {@code null} döner, dashboard yine açılır (kart "şu an yüklenemedi" gösterir).
 * Sonuç önbelleğe alınmaz: dashboard önbelleği budget verisi değişince silinir, grup harcaması ise budget'a
 * haber vermez; ayrıca group-service kapalıyken alınan {@code null} 10 dk boyunca saklanmamalı.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupSummaryService {

    private final GroupBalanceClient client;
    private final CircuitBreaker groupServiceCircuitBreaker;
    private final Retry groupServiceRetry;

    /** Kullanıcının grup özeti; group-service'e ulaşılamazsa ya da hata dönerse {@code null}. */
    public GroupBalanceSummary find(Long userId) {
        try {
            Supplier<GroupBalanceSummary> guarded =
                    CircuitBreaker.decorateSupplier(groupServiceCircuitBreaker, () -> client.balanceSummary(userId));
            return Retry.decorateSupplier(groupServiceRetry, guarded).get();
        } catch (RuntimeException ex) {
            if (ex instanceof CallNotPermittedException || GroupClientConfig.isTransient(ex)) {
                log.warn("S3 fallback: group-service'e ulaşılamadı, groupSummary null ({})",
                        ex.getClass().getSimpleName());
            } else {
                // 4xx (ör. yanlış internal anahtar) yapılandırma hatasıdır; dashboard yine de açılmalı
                log.error("S3 fallback: group-service beklenmeyen hata döndü, groupSummary null", ex);
            }
            return null;
        }
    }
}
