import { InjectionToken } from '@angular/core';

/** Tarih aralığı; uçlar yyyy-MM-dd ve dahil. Boş uç = sınırsız. */
export interface DateRange {
  start: string | null;
  end: string | null;
}

export const EMPTY_RANGE: DateRange = { start: null, end: null };

/** Backend kuralı (plan §15): iki uç da verildiğinde aralık en fazla 2 yıl. */
export const MAX_RANGE_YEARS = 2;

/** "Bugün"ü veren fonksiyon; testlerde sabit bir tarihle değiştirilir. */
export const TODAY = new InjectionToken<() => Date>('TODAY', { factory: () => () => new Date() });

/** Yerel saate göre yyyy-MM-dd (toISOString UTC'ye çevirip Türkiye'de gece yarısından sonra bir gün geri kayardı). */
export function toIsoDate(date: Date): string {
  const y = date.getFullYear();
  const m = String(date.getMonth() + 1).padStart(2, '0');
  const d = String(date.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export interface DateRangePreset {
  id: string;
  label: string;
  range: DateRange;
}

export function dateRangePresets(today: Date): DateRangePreset[] {
  const y = today.getFullYear();
  const m = today.getMonth();
  const daysAgo = (n: number) => new Date(y, m, today.getDate() - n);
  return [
    { id: 'this-month', label: 'Bu ay', range: { start: toIsoDate(new Date(y, m, 1)), end: toIsoDate(new Date(y, m + 1, 0)) } },
    { id: 'last-month', label: 'Geçen ay', range: { start: toIsoDate(new Date(y, m - 1, 1)), end: toIsoDate(new Date(y, m, 0)) } },
    { id: 'last-30', label: 'Son 30 gün', range: { start: toIsoDate(daysAgo(29)), end: toIsoDate(today) } },
    { id: 'this-year', label: 'Bu yıl', range: { start: `${y}-01-01`, end: `${y}-12-31` } },
  ];
}

/** Aralık hatası (Türkçe) ya da null. Backend'deki FILTER_INVALID_DATE_RANGE / TOO_LONG kurallarıyla aynı. */
export function dateRangeError(range: DateRange): string | null {
  if (!range.start || !range.end) {
    return null;
  }
  if (range.start > range.end) {
    return 'Başlangıç tarihi bitiş tarihinden sonra olamaz';
  }
  const [y, m, d] = range.start.split('-').map(Number);
  // Java LocalDate.plusYears gibi: 29 Şubat'tan 2 yıl sonrası 28 Şubat (JS Date 1 Mart'a taşardı)
  const lastDay = new Date(y + MAX_RANGE_YEARS, m, 0).getDate();
  const limit = toIsoDate(new Date(y + MAX_RANGE_YEARS, m - 1, Math.min(d, lastDay)));
  if (range.end > limit) {
    return `Tarih aralığı en fazla ${MAX_RANGE_YEARS} yıl olabilir`;
  }
  return null;
}
