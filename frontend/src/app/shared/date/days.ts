/**
 * "2026-12-14" ile bugün arasındaki takvim günü farkı: yarın 1, dün −1. Saat ve yaz saati geçişi sonucu
 * değiştirmez (iki tarih de UTC gece yarısına çevrilip karşılaştırılır). Abonelik ve fatura kartlarında kalan gün.
 */
export function daysUntil(isoDate: string, today: Date): number {
  const [year, month, day] = isoDate.split('-').map(Number);
  const target = Date.UTC(year, month - 1, day);
  const base = Date.UTC(today.getFullYear(), today.getMonth(), today.getDate());
  return Math.round((target - base) / 86_400_000);
}
