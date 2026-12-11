package com.cuzdan.budget.config;

import java.lang.reflect.Method;
import java.time.Clock;
import java.util.Arrays;
import java.util.stream.Collectors;
import org.springframework.cache.interceptor.KeyGenerator;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;

/**
 * Dashboard ve rapor önbelleklerinin anahtarı: {@code {userId}:{metot}:{parametreler}:{bugün}}, örn.
 * {@code 42:monthlyTrend:12:2026-12-11}. Redis'te {@code budget:report:42:monthlyTrend:12:2026-12-11}.
 * <ul>
 *   <li>userId başta: bir kullanıcının tüm kayıtları {@code {userId}:*} deseniyle silinir (UserCacheEvictor)</li>
 *   <li>Bugün sonda: boş bırakılan "bu ay", "yaklaşan 7 gün" ve günlük grafikteki "gelecek gün" bugüne bağlı;
 *       gece yarısı ya da ay başı geçince eski sonuç kendiliğinden kullanılmaz</li>
 *   <li>Boş parametre "-": {@code categoryDistribution(42, null, ...)} ile "EXPENSE" verilen istek ayrı kayıttır
 *       (sonuçları aynı olsa da; basitlik için)</li>
 * </ul>
 * İlk parametre userId olmalı; değilse uygulama açılışta değil ilk çağrıda hata verir.
 */
@Component(UserScopedKeyGenerator.NAME)
public class UserScopedKeyGenerator implements KeyGenerator {

    public static final String NAME = "userScopedKeyGenerator";

    private final Clock clock;

    public UserScopedKeyGenerator(Clock clock) {
        this.clock = clock;
    }

    @Override
    public Object generate(Object target, Method method, Object... params) {
        Assert.isTrue(params.length > 0 && params[0] instanceof Long,
                () -> method.getName() + ": önbellek anahtarı için ilk parametre userId (Long) olmalı");
        String rest = Arrays.stream(params, 1, params.length)
                .map(p -> p == null ? "-" : p.toString())
                .collect(Collectors.joining(":"));
        return params[0] + ":" + method.getName() + (rest.isEmpty() ? "" : ":" + rest) + ":" + TimeConfig.today(clock);
    }
}
