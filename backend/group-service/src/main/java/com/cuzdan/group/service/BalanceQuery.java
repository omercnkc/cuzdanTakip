package com.cuzdan.group.service;

import com.cuzdan.group.config.CacheNames;
import com.cuzdan.group.repository.BalanceRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Bakiye sorgusu ve önbelleği (plan §10: {@code group:balances:{groupId}}, 30 dk).
 * <p>
 * Ayrı bir bean olmasının nedeni Spring proxy'si: {@code @Cacheable}, metot dışarıdan (proxy üzerinden) çağrılınca
 * çalışır. GroupBalanceService kendi içinden çağırsaydı (self-invocation) önbellek hiç devreye girmezdi.
 * <p>
 * İki okuma yolu bilinçli olarak ayrı:
 * <ul>
 *   <li>{@link #cached}: ekranlar (üye listesi, bakiyeler, sadeleştirme). Birkaç milisaniyelik eski veri kabul.</li>
 *   <li>{@link #fresh}: kurallar (arşivleme, ayrılma, üye çıkarma, 5.10'da ödeme tutarı). Grup satırı kilitliyken
 *       doğrudan DB'den okunur; önbellekteki eski bir "0" yüzünden borçlu biri gruptan çıkamaz.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BalanceQuery {

    private final BalanceRepository balanceRepository;

    /** Önbellekte varsa oradan; yoksa DB'den okunur ve yazılır. */
    @Cacheable(cacheNames = CacheNames.BALANCES, key = "#groupId")
    public BalanceSnapshot cached(Long groupId) {
        log.debug("Bakiye önbellekte yok, DB'den hesaplanıyor: groupId={}", groupId);
        return fresh(groupId);
    }

    /** Her zaman DB. */
    public BalanceSnapshot fresh(Long groupId) {
        return new BalanceSnapshot(balanceRepository.netBalances(List.of(groupId)).stream()
                .map(row -> new BalanceSnapshot.Entry(row.getUserId(), row.getBalance()))
                .toList());
    }

    /**
     * Bakiyeyi değiştiren her yazmada (harcama ekle/düzenle/sil, 5.10'da ödeme onayı) çağrılır. Önbellek
     * yöneticisi transactionAware olduğu için silme, çağıranın işlemi commit edildikten sonra uygulanır; işlem geri
     * alınırsa hiç uygulanmaz.
     */
    @CacheEvict(cacheNames = CacheNames.BALANCES, key = "#groupId")
    public void evict(Long groupId) {
        log.debug("Bakiye önbelleği commit sonrası silinecek: groupId={}", groupId);
    }
}
