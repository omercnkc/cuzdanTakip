package com.cuzdan.budget.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

class CacheConfigTest {

    /** Önbelleğe girecek DTO'ların temsilcisi: record (final), enum, BigDecimal, LocalDate. */
    enum Kind { INCOME, EXPENSE }

    record SampleItem(Long id, String name, Kind type, BigDecimal amount, LocalDate date, boolean active) {
    }

    private static final BudgetCacheProperties PROPERTIES = new BudgetCacheProperties(Map.of(
            CacheNames.CATEGORIES, Duration.ofHours(1),
            CacheNames.DASHBOARD, Duration.ofMinutes(10),
            CacheNames.REPORT, Duration.ofMinutes(10)));

    private final RedisSerializer<Object> serializer = CacheConfig.valueSerializer();

    @Test
    void recordListesiTipleriKorunarakGeriOkunur() {
        List<SampleItem> original = List.of(
                new SampleItem(1L, "Market", Kind.EXPENSE, new BigDecimal("1234.50"), LocalDate.of(2026, 12, 10), true),
                new SampleItem(2L, "Maaş", Kind.INCOME, new BigDecimal("0.01"), LocalDate.of(2026, 1, 1), false));

        Object restored = serializer.deserialize(serializer.serialize(original));

        // Tip bilgisi olmasaydı elemanlar LinkedHashMap olarak gelirdi
        assertThat(restored).isInstanceOf(List.class).isEqualTo(original);
        assertThat(((List<?>) restored).getFirst()).isInstanceOf(SampleItem.class);
    }

    @Test
    void streamToListVeTekRecordGeriOkunur() {
        SampleItem item = new SampleItem(3L, "Kira", Kind.EXPENSE, new BigDecimal("15000.00"), LocalDate.of(2026, 12, 1), true);
        List<SampleItem> fromStream = java.util.stream.Stream.of(item).toList();

        assertThat(serializer.deserialize(serializer.serialize(fromStream))).isEqualTo(fromStream);
        assertThat(serializer.deserialize(serializer.serialize(item))).isEqualTo(item);
    }

    /** Faz 4'teki grafik yanıtlarına benzer: record içinde değiştirilemez liste ve map. */
    record ChartSample(List<String> labels, List<BigDecimal> series, Map<String, Long> counts) {
    }

    @Test
    void recordIcindekiDegistirilemezKoleksiyonlarGeriOkunur() {
        ChartSample chart = new ChartSample(List.of("2026-11", "2026-12"),
                List.of(new BigDecimal("10.50"), BigDecimal.ONE), Map.of("Market", 3L));

        assertThat(serializer.deserialize(serializer.serialize(chart))).isEqualTo(chart);
    }

    @Test
    void degerTipBilgiliJsonOlarakYazilir() {
        String json = new String(serializer.serialize(
                new SampleItem(1L, "Market", Kind.EXPENSE, BigDecimal.TEN, LocalDate.of(2026, 12, 10), true)),
                StandardCharsets.UTF_8);

        assertThat(json).contains("\"@class\"").contains(SampleItem.class.getName()).contains("\"Market\"");
    }

    @Test
    void izinVerilmeyenPakettekiSinifOkunmaz() {
        // Redis'e dışarıdan yazılmış, izin listesinde olmayan bir sınıfı oluşturmaya çalışan JSON
        byte[] malicious = """
                {"@class":"javax.naming.InitialContext"}
                """.getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> serializer.deserialize(malicious)).isInstanceOf(SerializationException.class);
    }

    @Test
    void anahtarOnekiPlandakiBicimdedir() {
        assertThat(CacheConfig.baseConfiguration().getKeyPrefixFor(CacheNames.CATEGORIES))
                .isEqualTo("budget:categories:");
    }

    @Test
    void herOnbellegeKendiTtlVerilir() {
        Map<String, RedisCacheConfiguration> configs = CacheConfig.cacheConfigurations(PROPERTIES);

        assertThat(ttlOf(configs.get(CacheNames.CATEGORIES))).isEqualTo(Duration.ofHours(1));
        assertThat(ttlOf(configs.get(CacheNames.DASHBOARD))).isEqualTo(Duration.ofMinutes(10));
        assertThat(ttlOf(configs.get(CacheNames.REPORT))).isEqualTo(Duration.ofMinutes(10));
        assertThat(configs.get(CacheNames.CATEGORIES).getKeyPrefixFor(CacheNames.CATEGORIES))
                .isEqualTo("budget:categories:");
    }

    @Test
    void nullDegerOnbellegeAlinmaz() {
        assertThat(CacheConfig.baseConfiguration().getAllowCacheNullValues()).isFalse();
    }

    @Test
    void yalnizcaTanimliOnbelleklerOlusturulur() {
        RedisCacheManager manager = new CacheConfig().cacheManager(mock(RedisConnectionFactory.class), PROPERTIES);
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames())
                .containsExactlyInAnyOrder(CacheNames.CATEGORIES, CacheNames.DASHBOARD, CacheNames.REPORT);
        assertThat(manager.getCache("tanimsiz")).isNull();
    }

    @Test
    void onbellekTransactionaDuyarliVeYazmalarSenkron() {
        // Asenkron yazma yalnızca reaktif destekli factory'de (Lettuce) devreye girer; bu yüzden düz mock
        // yerine gerçek LettuceConnectionFactory. Başlatılmadığı için Redis'e bağlanmaz.
        RedisCacheManager manager = new CacheConfig().cacheManager(new LettuceConnectionFactory(), PROPERTIES);
        manager.afterPropertiesSet();

        Cache cache = manager.getCache(CacheNames.CATEGORIES);
        // Evict commit sonrasına ertelenir
        assertThat(cache).isInstanceOf(TransactionAwareCacheDecorator.class);
        // Spring Data Redis 4 Lettuce'ta varsayılan olarak asenkron yazar; yolda kalan bir "yaz" sonraki "sil"i ezebilir
        Object writer = ((TransactionAwareCacheDecorator) cache).getTargetCache().getNativeCache();
        assertThat(ReflectionTestUtils.getField(writer, "asynchronousWrites")).isEqualTo(false);
    }

    @Test
    void pozitifOlmayanTtlReddedilir() {
        assertThatThrownBy(() -> new BudgetCacheProperties(Map.of("categories", Duration.ZERO)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cuzdan.cache.ttl.categories");
    }

    @Test
    void onbellekHatalariIstegiBozmaz() {
        CacheErrorHandler handler = new CacheConfig().errorHandler();
        Cache cache = mock(Cache.class);
        RuntimeException redisDown = new IllegalStateException("Redis kapalı");

        assertThatCode(() -> {
            handler.handleCacheGetError(redisDown, cache, 42L);
            handler.handleCachePutError(redisDown, cache, 42L, List.of());
            handler.handleCacheEvictError(redisDown, cache, 42L);
            handler.handleCacheClearError(redisDown, cache);
        }).doesNotThrowAnyException();
    }

    private static Duration ttlOf(RedisCacheConfiguration config) {
        return config.getTtlFunction().getTimeToLive("key", "value");
    }
}
