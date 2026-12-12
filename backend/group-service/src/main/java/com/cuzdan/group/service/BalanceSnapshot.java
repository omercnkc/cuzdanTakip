package com.cuzdan.group.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Grubun net bakiyeleri; Redis'te {@code group:balances:{groupId}} olarak saklanan değer.
 * <p>
 * Neden {@code Map<Long, BigDecimal>} değil? JSON'da nesne anahtarları her zaman metindir: {@code {"44": 63.33}}.
 * Tip bilgisi Map'in kendisi için yazılır, anahtarları için yazılmaz; geri okunurken anahtarlar String gelir ve
 * {@code map.get(44L)} sessizce null döner. Liste + record'da kimlik değer olarak saklanır, tipi korunur.
 * Liste ArrayList'e kopyalanır: {@code toList()}'in döndürdüğü JDK iç sınıfı tip bilgisiyle geri okunamaz.
 */
public record BalanceSnapshot(List<Entry> entries) {

    public BalanceSnapshot {
        entries = new ArrayList<>(entries);
    }

    /** @param balance pozitif alacaklı, negatif borçlu */
    public record Entry(Long userId, BigDecimal balance) {
    }

    /** userId → bakiye; listede olmayanın bakiyesi 0. */
    public Map<Long, BigDecimal> toMap() {
        Map<Long, BigDecimal> map = new HashMap<>();
        entries.forEach(e -> map.put(e.userId(), e.balance()));
        return map;
    }
}
