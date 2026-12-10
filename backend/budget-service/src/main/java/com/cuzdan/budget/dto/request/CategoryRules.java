package com.cuzdan.budget.dto.request;

/** Kategori alanlarının ortak doğrulama kuralları (DB kolonlarıyla uyumlu). */
final class CategoryRules {

    static final int NAME_MAX = 50;
    static final int ICON_MAX = 50;
    /** bootstrap-icons sınıf adı: bi-cart, bi-heart-pulse ... (frontend <i class="bi ..."> olarak basar) */
    static final String ICON_PATTERN = "^bi-[a-z0-9]+(-[a-z0-9]+)*$";
    static final String COLOR_PATTERN = "^#[0-9A-Fa-f]{6}$";

    private CategoryRules() {
    }
}
