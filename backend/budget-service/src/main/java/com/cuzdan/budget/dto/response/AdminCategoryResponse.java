package com.cuzdan.budget.dto.response;

import com.cuzdan.budget.entity.TransactionType;

/**
 * Admin ekranındaki sistem kategorisi.
 *
 * @param code      kodun dayandığı kategorilerde sabit anahtar (ör. GROUP_EXPENSE), diğerlerinde null
 * @param deletable false ise kategori kod tarafından kullanılıyor; admin ekranı sil butonunu gizler
 */
public record AdminCategoryResponse(Long id, String code, String name, TransactionType type, String icon,
                                    String color, boolean active, boolean deletable) {
}
