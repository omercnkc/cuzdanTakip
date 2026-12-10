package com.cuzdan.budget.entity;

import java.util.Set;

/**
 * Uygulama kodunun ada bağlı kalmadan bulduğu sistem kategorilerinin sabit kodları (categories.code).
 * Admin bu kategorilerin adını/ikonunu/rengini değiştirebilir; kod değişmediği için akışlar bozulmaz.
 */
public final class SystemCategoryCodes {

    /** Grup harcamasındaki payın kişisel gideri bu kategoriye yazılır (Faz 5). */
    public static final String GROUP_EXPENSE = "GROUP_EXPENSE";

    /** Silinemez ve pasifleştirilemez: kod tarafından kullanılıyor. */
    public static final Set<String> PROTECTED = Set.of(GROUP_EXPENSE);

    private SystemCategoryCodes() {
    }

    public static boolean isProtected(String code) {
        return code != null && PROTECTED.contains(code);
    }
}
