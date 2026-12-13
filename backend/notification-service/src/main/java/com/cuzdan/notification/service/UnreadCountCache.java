package com.cuzdan.notification.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Okunmamış bildirim sayısının Redis cache'i: {@code notif:unread:{userId}} → sayı, TTL 5 dk (plan §10). Frontend
 * zil ikonu için her 30 sn'de bir sorar; cache sayesinde çoğu istek veritabanına inmez.
 * <p>
 * Yeni bildirim, okundu işaretleme ve silmede anahtar <b>silinir</b> (sayı arttırılıp azaltılmaz): bir sonraki
 * okuma veritabanından doğru sayıyı getirir, artırma/azaltma hatalarının birikmesi riski olmaz. Silme işlem
 * commit edildikten <b>sonra</b> yapılır; öncesinde yapılsaydı commit'ten önce gelen bir okuma eski sayıyı cache'e
 * geri yazabilirdi. Kalan küçük yarış (okuma DB'den eski sayıyı aldıktan sonra commit + silme olur, ardından
 * okuma eski sayıyı yazar) en fazla TTL kadar sürer.
 * <p>
 * Cache bir hızlandırıcıdır: Redis'e ulaşılamazsa hata fırlatılmaz, sayı veritabanından okunur.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UnreadCountCache {

    static final String PREFIX = "notif:unread:";
    static final Duration TTL = Duration.ofMinutes(5);
    /** Toplu silmede tek DEL komutundaki anahtar sayısı (duyuru binlerce kullanıcıya gider). */
    private static final int DELETE_CHUNK = 1000;

    private final StringRedisTemplate redis;

    /** @return cache'teki sayı; yoksa ya da Redis'e ulaşılamıyorsa null */
    public Long get(Long userId) {
        try {
            String value = redis.opsForValue().get(key(userId));
            return value == null ? null : Long.valueOf(value);
        } catch (DataAccessException | NumberFormatException ex) {
            log.warn("Okunmamış sayısı cache'ten okunamadı: userId={}, {}", userId, ex.getMessage());
            return null;
        }
    }

    public void put(Long userId, long count) {
        try {
            redis.opsForValue().set(key(userId), Long.toString(count), TTL);
        } catch (DataAccessException ex) {
            log.warn("Okunmamış sayısı cache'e yazılamadı: userId={}, {}", userId, ex.getMessage());
        }
    }

    public void evictAfterCommit(Long userId) {
        evictAfterCommit(List.of(userId));
    }

    /** İşlem varsa commit sonrasına ertelenir (geri alınırsa hiç silinmez), yoksa hemen silinir. */
    public void evictAfterCommit(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        List<String> keys = userIds.stream().distinct().map(UnreadCountCache::key).toList();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    delete(keys);
                }
            });
        } else {
            delete(keys);
        }
    }

    private void delete(List<String> keys) {
        try {
            for (int i = 0; i < keys.size(); i += DELETE_CHUNK) {
                redis.delete(new ArrayList<>(keys.subList(i, Math.min(i + DELETE_CHUNK, keys.size()))));
            }
        } catch (DataAccessException ex) {
            // Silinemeyen sayı en fazla TTL (5 dk) eski kalır
            log.warn("Okunmamış sayısı cache'i silinemedi ({} anahtar): {}", keys.size(), ex.getMessage());
        }
    }

    static String key(Long userId) {
        return PREFIX + userId;
    }
}
