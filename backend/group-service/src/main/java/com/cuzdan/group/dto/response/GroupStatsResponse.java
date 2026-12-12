package com.cuzdan.group.dto.response;

/**
 * GET /internal/stats (plan §5.1 S7): admin özet paneli. Yalnızca toplu sayılar; plan §11'deki gizlilik kuralı
 * gereği tutar, ad ya da grup ayrıntısı yok.
 *
 * @param totalGroups        arşivliler dahil tüm gruplar
 * @param activeGroups       ACTIVE gruplar
 * @param totalGroupExpenses silinmemiş grup harcaması sayısı (tutar değil)
 */
public record GroupStatsResponse(long totalGroups, long activeGroups, long totalGroupExpenses) {
}
