/** Ay ("2026-12") yardımcıları. Backend YearMonth'u bu biçimde alır ve döndürür. */

const PERIOD_PATTERN = /^(\d{4})-(0[1-9]|1[0-2])$/;

export function isValidPeriod(value: string | null | undefined): value is string {
  return !!value && PERIOD_PATTERN.test(value);
}

/** Yerel tarihin ayı. */
export function toPeriod(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

/** Ay kaydırma; yıl geçişleri dahil (2026-12 + 1 → 2027-01). */
export function shiftPeriod(period: string, months: number): string {
  const [year, month] = period.split('-').map(Number);
  return toPeriod(new Date(year, month - 1 + months, 1));
}

/** "2026-12" → "Aralık 2026". */
export function formatPeriod(period: string): string {
  const [year, month] = period.split('-').map(Number);
  return new Intl.DateTimeFormat('tr-TR', { month: 'long', year: 'numeric' }).format(new Date(year, month - 1, 1));
}

/** Ayın ilk ve son günü: "2026-02" → { startDate: "2026-02-01", endDate: "2026-02-28" } (rapor uçları ve liste filtresi). */
export function periodRange(period: string): { startDate: string; endDate: string } {
  const [year, month] = period.split('-').map(Number);
  const lastDay = new Date(year, month, 0).getDate(); // 0. gün = önceki ayın son günü
  return { startDate: `${period}-01`, endDate: `${period}-${String(lastDay).padStart(2, '0')}` };
}
