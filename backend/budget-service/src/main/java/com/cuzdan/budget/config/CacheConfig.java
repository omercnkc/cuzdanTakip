package com.cuzdan.budget.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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
 * Redis önbelleği (plan §10). {@code @Cacheable} / {@code @CacheEvict} buradaki yöneticiyi kullanır.
 * <ul>
 *   <li>Anahtar: {@code budget:{önbellek}:{anahtar}}, örn. {@code budget:categories:42}</li>
 *   <li>Değer: tip bilgili JSON ({@code @class}); yalnızca güvenli paketlerdeki sınıflar okunur</li>
 *   <li>TTL: önbellek başına, {@link BudgetCacheProperties}</li>
 *   <li>Evict işlemleri DB transaction'ı commit edildikten sonra uygulanır</li>
 *   <li>Redis erişilemezse hata loglanır, veri DB'den gelir (istek 500 almaz)</li>
 * </ul>
 */
@Slf4j
@Configuration
@EnableCaching
@EnableConfigurationProperties(BudgetCacheProperties.class)
public class CacheConfig implements CachingConfigurer {

    static final String KEY_PREFIX = "budget:";

    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory, BudgetCacheProperties properties) {
        RedisCacheWriter writer = RedisCacheWriter.create(connectionFactory, configurer -> configurer
                // clear() / pattern silme KEYS yerine SCAN ile yapılır; KEYS büyük veride Redis'i bloklar
                .batchStrategy(BatchStrategies.scan(1000))
                // Spring Data Redis 4 Lettuce ile varsayılan olarak asenkron yazar. O durumda yolda olan
                // eski bir "yaz" komutu, kendisinden sonra gönderilen "sil"den sonra işlenip eski veriyi
                // TTL boyunca önbellekte bırakabilir. Yazmalar senkron yapılır.
                .immediateWrites());

        return RedisCacheManager.builder(writer)
                .cacheDefaults(baseConfiguration())
                .withInitialCacheConfigurations(cacheConfigurations(properties))
                .disableCreateOnMissingCache()
                .transactionAware()
                .build();
    }

    /** Ortak ayarlar: anahtar öneki, String anahtar, JSON değer, null değer saklanmaz. */
    static RedisCacheConfiguration baseConfiguration() {
        return RedisCacheConfiguration.defaultCacheConfig()
                .computePrefixWith(cacheName -> KEY_PREFIX + cacheName + ":")
                .serializeKeysWith(SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(SerializationPair.fromSerializer(valueSerializer()))
                .disableCachingNullValues();
    }

    static Map<String, RedisCacheConfiguration> cacheConfigurations(BudgetCacheProperties properties) {
        RedisCacheConfiguration base = baseConfiguration();
        return properties.ttl().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> base.entryTtl(e.getValue())));
    }

    /**
     * Tip bilgili JSON. Tip bilgisi olmadan {@code List<CategoryResponse>} okunurken elemanlar
     * LinkedHashMap olarak gelir ve ClassCastException atılır. Tip bilgisi yalnızca aşağıdaki
     * paketler için kabul edilir: Redis'e yazılmış kötü niyetli bir JSON rastgele sınıf oluşturamaz.
     */
    static RedisSerializer<Object> valueSerializer() {
        PolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.cuzdan.")
                .allowIfSubType("java.util.")
                .allowIfSubType("java.time.")
                .allowIfSubType("java.math.")
                .allowIfSubType("java.lang.")
                .build();
        return new CollectionNormalizingSerializer(GenericJacksonJsonRedisSerializer.builder()
                .enableDefaultTyping(validator)
                .build());
    }

    /**
     * {@code List.of(...)} ve {@code stream().toList()} gibi değiştirilemez koleksiyonlar (JDK'nın
     * final iç sınıfları) en üst seviyede tip bilgisi olmadan yazılır ve geri okunamaz. Bu yüzden
     * yazmadan önce ArrayList / LinkedHashSet / LinkedHashMap'e kopyalanır. Okunan değer değiştirilebilir
     * koleksiyon olur; çağıran taraf için fark yoktur.
     */
    static final class CollectionNormalizingSerializer implements RedisSerializer<Object> {

        private final RedisSerializer<Object> delegate;

        CollectionNormalizingSerializer(RedisSerializer<Object> delegate) {
            this.delegate = delegate;
        }

        @Override
        public byte[] serialize(Object value) {
            return delegate.serialize(normalize(value));
        }

        @Override
        public Object deserialize(byte[] bytes) {
            return delegate.deserialize(bytes);
        }

        private static Object normalize(Object value) {
            return switch (value) {
                case ArrayList<?> list -> list;
                case List<?> list -> new ArrayList<>(list);
                case LinkedHashSet<?> set -> set;
                case Set<?> set -> new LinkedHashSet<>(set);
                case LinkedHashMap<?, ?> map -> map;
                case Map<?, ?> map -> new LinkedHashMap<>(map);
                case null, default -> value;
            };
        }
    }

    /** Önbellek hataları isteği bozmaz: okuma hatasında metot çalışır, yazma/silme hatası loglanır. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    static final class LoggingCacheErrorHandler implements CacheErrorHandler {

        @Override
        public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
            log.warn("Önbellekten okunamadı, veri DB'den alınıyor: cache={}, key={}, hata={}",
                    cache.getName(), key, e.toString());
        }

        @Override
        public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
            log.warn("Önbelleğe yazılamadı: cache={}, key={}, hata={}", cache.getName(), key, e.toString());
        }

        @Override
        public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
            // TTL dolunca kayıt zaten silinir; en kötü durumda TTL boyunca eski veri görülür
            log.error("Önbellekten silinemedi, TTL dolana kadar eski veri dönebilir: cache={}, key={}, hata={}",
                    cache.getName(), key, e.toString());
        }

        @Override
        public void handleCacheClearError(RuntimeException e, Cache cache) {
            log.error("Önbellek temizlenemedi: cache={}, hata={}", cache.getName(), e.toString());
        }
    }
}
