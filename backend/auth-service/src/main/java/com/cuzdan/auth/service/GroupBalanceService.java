package com.cuzdan.auth.service;

import com.cuzdan.auth.client.GroupBalanceClient;
import com.cuzdan.auth.client.GroupBalanceSummary;
import com.cuzdan.auth.config.GroupClientConfig;
import com.cuzdan.auth.exception.AuthErrorCode;
import com.cuzdan.common.exception.BusinessException;
import com.cuzdan.common.exception.CommonErrorCode;
import com.cuzdan.common.exception.ServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Hesap kapatmadan önce grup bakiyesi kontrolü (plan §5.1 S8). Çağrı şu katmanlardan geçer:
 * <pre>
 *   Retry( CircuitBreaker( Feign isteği — 2 sn zaman aşımı ) )
 * </pre>
 * Fallback yok, güvenli taraf seçilir: bakiye doğrulanamazsa hesap kapatılmaz (503). budget-service'teki S3'ün
 * tersi: orada kart boş kalabilir, burada yanlışlıkla kapatılan hesap gruptaki borçları sahipsiz bırakırdı.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GroupBalanceService {

    private final GroupBalanceClient client;
    private final CircuitBreaker groupServiceCircuitBreaker;
    private final Retry groupServiceRetry;

    /**
     * Borç ve alacak sıfırsa sessizce döner.
     *
     * @throws BusinessException           422 GROUP_BALANCE_NOT_ZERO: herhangi bir grupta borç veya alacak var
     * @throws ServiceUnavailableException 503 SERVICE_UNAVAILABLE: group-service'ten doğrulanamadı
     */
    public void requireSettled(Long userId) {
        GroupBalanceSummary summary = fetch(userId);
        if (!summary.isSettled()) {
            log.info("Hesap kapatma reddedildi, grup bakiyesi sıfır değil: userId={} borç={} alacak={}",
                    userId, summary.totalOwed(), summary.totalReceivable());
            throw new BusinessException(AuthErrorCode.GROUP_BALANCE_NOT_ZERO);
        }
    }

    private GroupBalanceSummary fetch(Long userId) {
        try {
            Supplier<GroupBalanceSummary> guarded =
                    CircuitBreaker.decorateSupplier(groupServiceCircuitBreaker, () -> client.balanceSummary(userId));
            return Retry.decorateSupplier(groupServiceRetry, guarded).get();
        } catch (RuntimeException ex) {
            if (ex instanceof CallNotPermittedException || GroupClientConfig.isTransient(ex)) {
                log.warn("S8: group-service'e ulaşılamadı, hesap kapatılmıyor ({})", ex.getClass().getSimpleName());
            } else {
                // 4xx (ör. yanlış internal anahtar) kullanıcıya 401/404 olarak sızmamalı: frontend 401'de oturumu
                // yenilemeye çalışırdı. Yapılandırma hatasıdır; yine "doğrulanamadı" sayılır.
                log.error("S8: group-service beklenmeyen hata döndü, hesap kapatılmıyor", ex);
            }
            throw new ServiceUnavailableException(CommonErrorCode.SERVICE_UNAVAILABLE, ex);
        }
    }
}
