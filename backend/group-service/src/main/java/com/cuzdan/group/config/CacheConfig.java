package com.cuzdan.group.config;

import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.BatchStrategies;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.jsontype.PolymorphicTypeValidator;

/**
 * Redis önbelleği (plan §10; budget-service'teki yapının sadeleştirilmiş hali, tek önbellek var).
 * <ul>
 *   <li>Anahtar: {@code group:balances:{groupId}}</li>
 *   <li>Değer: tip bilgili JSON; yalnızca güvenli paketlerdeki sınıflar okunur</li>
 *   <li>{@code transactionAware}: {@code @CacheEvict} DB işlemi commit edildikten SONRA uygulanır. Önce silinseydi,
 *       commit'ten önce gelen bir okuma eski veriyi DB'den okuyup önbelleğe geri yazabilirdi.</li>
 *   <li>Redis erişilemezse hata loglanır, veri DB'den gelir (istek 500 almaz)</li>
 * </ul>
 */
@Slf4j
@Configuration
@EnableCaching
@EnableConfigurationProperties(GroupCacheProperties.class)
public class CacheConfig implements CachingConfigurer {

    static final String KEY_PREFIX = "group:";

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory, GroupCacheProperties properties) {
        RedisCacheWriter writer = RedisCacheWriter.create(connectionFactory, configurer -> configurer
                .batchStrategy(BatchStrategies.scan(1000))
                // Lettuce varsayılanı asenkron yazma: yolda kalan eski bir "yaz", sonraki "sil"den sonra işlenip
                // eski bakiyeyi TTL boyunca bırakabilirdi. Yazmalar senkron.
                .immediateWrites());
        RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
                .computePrefixWith(cacheName -> KEY_PREFIX + cacheName + ":")
                .serializeKeysWith(SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(SerializationPair.fromSerializer(valueSerializer()))
                .disableCachingNullValues();
        return RedisCacheManager.builder(writer)
                .cacheDefaults(base)
                .withInitialCacheConfigurations(Map.of(CacheNames.BALANCES, base.entryTtl(properties.balancesTtl())))
                // Tanımsız bir ad kullanılırsa hata: TTL'siz, unutulmuş önbellek oluşmaz
                .disableCreateOnMissingCache()
                .transactionAware()
                .build();
    }

    /**
     * Tip bilgili JSON ({@code @class}). Tip bilgisi olmadan değer LinkedHashMap olarak okunur ve
     * ClassCastException alınırdı. Tip bilgisi yalnızca aşağıdaki paketlerden kabul edilir: Redis'e yazılmış
     * kötü niyetli bir JSON rastgele bir sınıfı oluşturtamaz (deserialization saldırısı).
     */
    static RedisSerializer<Object> valueSerializer() {
        PolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.cuzdan.")
                .allowIfSubType("java.util.")
                .allowIfSubType("java.math.")
                .allowIfSubType("java.lang.")
                .build();
        return GenericJacksonJsonRedisSerializer.builder().enableDefaultTyping(validator).build();
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    /** Önbellek hataları isteği bozmaz: okuma hatasında metot çalışır, yazma/silme hatası loglanır. */
    static final class LoggingCacheErrorHandler implements CacheErrorHandler {

        @Override
        public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
            log.warn("Önbellekten okunamadı, veri DB'den alınıyor: cache={}, key={}, hata={}", cache.getName(), key,
                    e.toString());
        }

        @Override
        public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
            log.warn("Önbelleğe yazılamadı: cache={}, key={}, hata={}", cache.getName(), key, e.toString());
        }

        @Override
        public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
            log.error("Önbellekten silinemedi, TTL dolana kadar eski bakiye dönebilir: cache={}, key={}, hata={}",
                    cache.getName(), key, e.toString());
        }

        @Override
        public void handleCacheClearError(RuntimeException e, Cache cache) {
            log.error("Önbellek temizlenemedi: cache={}, hata={}", cache.getName(), e.toString());
        }
    }
}
