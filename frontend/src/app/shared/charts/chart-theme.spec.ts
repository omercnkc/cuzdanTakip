import { registerLocaleData } from '@angular/common';
import localeTr from '@angular/common/locales/tr';
import {
  axisLabel,
  chartStatus,
  valueOrNothing,
  CHART_PALETTE,
  formatCompactMoney,
  formatMoney,
  formatPercent,
  isPieEmpty,
  isSeriesEmpty,
  seriesColors,
  sliceColors,
  TR_LOCALE,
  tooltipLabel,
} from './chart-theme';

registerLocaleData(localeTr); // uygulamada app.config.ts yapar; testler kendisi kaydeder

describe('chart-theme', () => {
  it('para: tam biçim, kısa eksen biçimi ve null için tire', () => {
    expect(formatMoney(1234.5)).toBe('1.234,50 ₺');
    expect(formatMoney(null)).toBe('—');
    expect(formatCompactMoney(950)).toBe('950 ₺');
    expect(formatCompactMoney(12500)).toBe('12,5 B ₺');
    expect(formatCompactMoney(1250000)).toBe('1,3 Mn ₺');
    expect(formatPercent(45.4)).toBe('%45');
  });

  it('tarih anahtarları: eksende kısa, tooltip\'te uzun Türkçe; tarih değilse olduğu gibi', () => {
    expect(axisLabel('2026-01')).toBe('Oca 26');
    expect(axisLabel('2026-12-05')).toBe('5');
    expect(axisLabel('Market')).toBe('Market');
    expect(tooltipLabel('2026-01')).toBe('Ocak 2026');
    expect(tooltipLabel('2026-12-05')).toBe('5 Aralık Cumartesi');
    expect(tooltipLabel('Market')).toBe('Market');
  });

  it('Türkçe yerel ayar: ay ve gün adları ApexCharts sırasında (gün listesi Pazar ile başlar)', () => {
    expect(TR_LOCALE.options!.months![0]).toBe('Ocak');
    expect(TR_LOCALE.options!.shortMonths![11]).toBe('Ara');
    expect(TR_LOCALE.options!.days![0]).toBe('Pazar');
    expect(TR_LOCALE.options!.days![6]).toBe('Cumartesi');
  });

  it('dilim renkleri: backend her dilime renk verdiyse onlar, eksikse palet', () => {
    expect(sliceColors(['#111111', '#222222'], 2)).toEqual(['#111111', '#222222']);
    expect(sliceColors([], 3)).toEqual(CHART_PALETTE.slice(0, 3));
    expect(sliceColors([], 12)[10]).toBe(CHART_PALETTE[0]); // palet döner
  });

  it('seri renkleri: Gelir yeşil, Gider kırmızı; bilinmeyen ad paletten', () => {
    expect(seriesColors(['Gelir', 'Gider', 'Başka'])).toEqual(['#16a34a', '#dc2626', CHART_PALETTE[2]]);
  });

  it('boş veri: dilim yok / hepsi 0 / yalnız null ve 0 → boş', () => {
    expect(isPieEmpty(null)).toBe(true);
    expect(isPieEmpty({ keys: [], labels: [], series: [], colors: [], total: 0 })).toBe(true);
    expect(isPieEmpty({ keys: ['1'], labels: ['Market'], series: [10], colors: [], total: 10 })).toBe(false);

    expect(isSeriesEmpty(undefined)).toBe(true);
    expect(isSeriesEmpty({ categories: ['2026-12-01', '2026-12-02'], series: [{ name: 'Gider', data: [0, null] }] }))
      .toBe(true);
    expect(isSeriesEmpty({ categories: ['2026-01'], series: [{ name: 'Gelir', data: [0] }, { name: 'Gider', data: [5] }] }))
      .toBe(false);
  });

  it('durum: yükleniyor boşluktan önce gelir', () => {
    expect(chartStatus(true, true)).toBe('loading');
    expect(chartStatus(false, true)).toBe('empty');
    expect(chartStatus(false, false)).toBe('ready');
  });

  it('durum: hata boşluktan önce, yüklemeden sonra gelir ("Tekrar dene" basılınca yeniden iskelet)', () => {
    expect(chartStatus(false, true, true)).toBe('error');
    expect(chartStatus(false, false, true)).toBe('error');
    expect(chartStatus(true, true, true)).toBe('loading');
  });

  it('valueOrNothing: hatalı kaynakta value() çağırmaz (Angular orada istisna fırlatır)', () => {
    const failed = { hasValue: () => false, value: () => { throw new Error('Resource is currently in an error state'); } };
    expect(valueOrNothing(failed)).toBeUndefined();
    expect(valueOrNothing({ hasValue: () => true, value: () => 42 })).toBe(42);
  });
});
