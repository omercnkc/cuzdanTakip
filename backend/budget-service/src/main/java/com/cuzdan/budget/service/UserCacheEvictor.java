package com.cuzdan.budget.service;

import com.cuzdan.budget.config.CacheNames;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Bir kullanıcının dashboard ve rapor önbelleğini siler (4.3): {@code budget:dashboard:{userId}:*} ve
 * {@code budget:report:{userId}:*}. Gelir/gider, bütçe, abonelik, fatura ya da kategori değiştiren her yazma
 * işlemi çağırır.
 * <p>
 * Silme DB transaction'ı commit edildikten sonra yapılır: önce silinseydi, commit'ten önce gelen bir okuma eski
 * veriyi tekrar önbelleğe yazabilirdi. Transaction geri alınırsa silme de yapılmaz (veri değişmedi).
 * Kalan küçük pencere: commit'ten önce başlayıp silmeden sonra biten bir okuma eski sonucu yazabilir; en fazla
 * TTL (10 dk) kadar görülür. SCAN ile silinir (CacheConfig: BatchStrategies.scan), Redis bloklanmaz.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserCacheEvictor {

    static final List<String> USER_CACHES = List.of(CacheNames.DASHBOARD, CacheNames.REPORT);

    private final CacheManager cacheManager;

    /** Bu kullanıcının dashboard ve rapor kayıtları (commit sonrası). */
    public void evict(Long userId) {
        afterCommit(() -> USER_CACHES.forEach(name -> clear(name, userId + ":*")));
    }

    /** Tüm kullanıcılarınki: sistem kategorisi (ad, renk) değişince herkesin grafiği etkilenir. */
    public void evictAllUsers() {
        afterCommit(() -> USER_CACHES.forEach(name -> clear(name, null)));
    }

    private void clear(String cacheName, String keyPattern) {
        Cache cache = cacheManager.getCache(cacheName);
        if (cache == null) {
            return;
        }
        // Transaction-aware yönetici sarmalar; zaten commit sonrasındayız, asıl önbelleğe doğrudan gidilir
        Cache target = cache instanceof TransactionAwareCacheDecorator decorator ? decorator.getTargetCache() : cache;
        try {
            if (keyPattern != null && target instanceof RedisCache redisCache) {
                redisCache.clear(keyPattern);
            } else {
                target.clear();
            }
        } catch (RuntimeException e) {
            // Redis erişilemezse istek bozulmaz; TTL dolunca kayıt zaten silinir (CacheConfig hata politikası)
            log.error("Önbellek silinemedi, TTL dolana kadar eski veri dönebilir: cache={}, desen={}, hata={}",
                    cacheName, keyPattern, e.toString());
        }
    }

    private static void afterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}
