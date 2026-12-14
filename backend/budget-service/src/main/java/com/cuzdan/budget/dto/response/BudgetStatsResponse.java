package com.cuzdan.budget.dto.response;

/**
 * GET /internal/stats (plan §5.1 S6): admin özet paneli. Gizlilik kuralı (plan §13.2) gereği yalnızca toplu sayılar;
 * group-service'teki S7 gibi tutar yok. Tutar toplamı ayrıca farklı para birimlerini karıştırırdı.
 *
 * @param totalTransactions  silinmemiş tüm gelir/gider kayıtları (grup payı ve abonelikten doğanlar dahil)
 * @param totalSubscriptions ACTIVE abonelikler (duraklatılan ve iptal edilenler hariç)
 * @param monthlyVolume      bu ay (Europe/Istanbul) tarihli kayıt sayısı
 */
public record BudgetStatsResponse(long totalTransactions, long totalSubscriptions, long monthlyVolume) {
}
