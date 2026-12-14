import { ApexChart, ApexLocale } from 'ng-apexcharts';
import { MoneyPipe } from '../pipes/money.pipe';
import { ChartStatus, PieChartData, SeriesChartData } from './chart.models';

/**
 * Bütün grafiklerin ortak teması: ₺ biçimi, Türkçe ay/gün adları, renkler, boş veri kuralı.
 * Saf fonksiyonlar: Angular'a bağlı değiller, birim testi kolay.
 */

// ---------- Para ----------

const money = new MoneyPipe();

/** Tooltip ve toplam etiketi: 1234.5 → "1.234,50 ₺". null (henüz yaşanmamış gün) → "—". */
export function formatMoney(value: number | null | undefined): string {
  return value === null || value === undefined ? '—' : money.transform(value);
}

const compactNumber = new Intl.NumberFormat('tr-TR', { notation: 'compact', maximumFractionDigits: 1 });

/**
 * Eksen etiketi, dar alanda: 12500 → "12,5 B ₺", 1250000 → "1,3 Mn ₺".
 * Intl sayı ile "B" arasına bölünmez boşluk (U+00A0) koyar; MoneyPipe ile aynı görünsün diye düz boşluğa çevrilir.
 */
export function formatCompactMoney(value: number): string {
  return `${compactNumber.format(value).replace(/\u00A0/g, ' ')} ₺`;
}

/** Donut dilim yüzdesi, Türkçe yazımla yüzde işareti önde: 45.4 → "%45". */
export function formatPercent(value: number): string {
  return `%${Math.round(value)}`;
}

// ---------- Tarih etiketleri ----------

const MONTH_KEY = /^(\d{4})-(\d{2})$/;
const DAY_KEY = /^(\d{4})-(\d{2})-(\d{2})$/;

const shortMonthYear = new Intl.DateTimeFormat('tr-TR', { month: 'short', year: '2-digit' });
const longMonthYear = new Intl.DateTimeFormat('tr-TR', { month: 'long', year: 'numeric' });
const longDay = new Intl.DateTimeFormat('tr-TR', { day: 'numeric', month: 'long', weekday: 'long' });

/** "2026-12-05" → yerel saatle 5 Aralık 00:00. `new Date("2026-12-05")` UTC sayılır, bazı saat dilimlerinde gün kayar. */
function parseKey(key: string): { kind: 'month' | 'day'; date: Date } | null {
  const day = DAY_KEY.exec(key);
  if (day) {
    return { kind: 'day', date: new Date(+day[1], +day[2] - 1, +day[3]) };
  }
  const month = MONTH_KEY.exec(key);
  return month ? { kind: 'month', date: new Date(+month[1], +month[2] - 1, 1) } : null;
}

/** x ekseni (kısa): "2026-01" → "Oca 26", "2026-12-05" → "5"; tarih değilse (kategori adı) olduğu gibi. */
export function axisLabel(key: string): string {
  const parsed = parseKey(key);
  if (!parsed) {
    return key;
  }
  return parsed.kind === 'day' ? String(parsed.date.getDate()) : shortMonthYear.format(parsed.date);
}

/** Tooltip başlığı (uzun): "2026-01" → "Ocak 2026", "2026-12-05" → "5 Aralık Cumartesi". */
export function tooltipLabel(key: string): string {
  const parsed = parseKey(key);
  if (!parsed) {
    return key;
  }
  return (parsed.kind === 'day' ? longDay : longMonthYear).format(parsed.date);
}

/** ApexCharts'ın kendi tarih metinleri (datetime ekseni, menüler) için Türkçe yerel ayar; adlar Intl'den üretilir. */
function names(count: number, format: Intl.DateTimeFormatOptions, dateOf: (i: number) => Date): string[] {
  const formatter = new Intl.DateTimeFormat('tr-TR', format);
  return Array.from({ length: count }, (_, i) => formatter.format(dateOf(i)));
}
const monthDate = (i: number) => new Date(2026, i, 1);
const dayDate = (i: number) => new Date(2026, 1, i + 1); // 1 Şubat 2026 Pazar: i=0 → Pazar (ApexCharts sırası)

export const TR_LOCALE: ApexLocale = {
  name: 'tr',
  options: {
    months: names(12, { month: 'long' }, monthDate),
    shortMonths: names(12, { month: 'short' }, monthDate),
    days: names(7, { weekday: 'long' }, dayDate),
    shortDays: names(7, { weekday: 'short' }, dayDate),
  },
};

// ---------- Renkler ----------

/** Kategori rengi olmayan dilimler için palet (category-options'taki hazır renklerle uyumlu). */
export const CHART_PALETTE: readonly string[] = [
  '#6366F1', '#F97316', '#0EA5E9', '#22C55E', '#EC4899', '#EAB308', '#8B5CF6', '#14B8A6', '#EF4444', '#64748B',
];

/** Backend'in seri adları → anlam renkleri (_variables.scss: $income, $expense, $primary). */
export const SERIES_COLORS: Readonly<Record<string, string>> = {
  Gelir: '#16a34a',
  Gider: '#dc2626',
  Limit: '#94a3b8',
  Gerçekleşen: '#4f46e5',
};

/** Dilim renkleri: backend her dilime renk verdiyse onlar (kategori renkleri), yoksa palet sırayla. */
export function sliceColors(colors: readonly string[], count: number): string[] {
  if (colors.length === count) {
    return [...colors];
  }
  return Array.from({ length: count }, (_, i) => CHART_PALETTE[i % CHART_PALETTE.length]);
}

/** Seri renkleri: bilinen adlar sabit renk alır (Gelir hep yeşil), bilinmeyenler paletten. */
export function seriesColors(names: readonly string[]): string[] {
  return names.map((name, i) => SERIES_COLORS[name] ?? CHART_PALETTE[i % CHART_PALETTE.length]);
}

// ---------- Ortak ayarlar ----------

/** Her grafiğin `chart` bloğu: tema fontu, araç çubuğu ve yakınlaştırma kapalı, Türkçe. */
export function baseChart(type: NonNullable<ApexChart['type']>, height: number): ApexChart {
  return {
    type,
    height,
    fontFamily: 'inherit',
    parentHeightOffset: 0,
    toolbar: { show: false },
    zoom: { enabled: false },
    locales: [TR_LOCALE],
    defaultLocale: 'tr',
    animations: { enabled: true, speed: 400 },
  };
}

// ---------- Durum ----------

/** Dilim yoksa ya da hepsi 0 ise boş. */
export function isPieEmpty(data: PieChartData | null | undefined): boolean {
  return !data || data.series.every((value) => !value);
}

/** Hiçbir seride 0'dan farklı değer yoksa boş (backend boş ayları 0 ile doldurur; eksen var ama veri yok). */
export function isSeriesEmpty(data: SeriesChartData | null | undefined): boolean {
  return !data || data.series.every((s) => s.data.every((value) => !value));
}

export function chartStatus(loading: boolean, empty: boolean, failed = false): ChartStatus {
  return loading ? 'loading' : failed ? 'error' : empty ? 'empty' : 'ready';
}

/**
 * Bir rxResource'un değerini HATA durumunda patlamadan okur. Angular 20+ `resource.value()` hata
 * durumundaki kaynakta istisna fırlatır; şablonda doğrudan okunursa tek bir uç hata verdiğinde
 * bütün sayfa çizilemez. Hata varsa undefined döner, grafik "yüklenemedi" kutusunu gösterir.
 */
export function valueOrNothing<T>(resource: { hasValue(): boolean; value(): T }): T | undefined {
  return resource.hasValue() ? resource.value() : undefined;
}
