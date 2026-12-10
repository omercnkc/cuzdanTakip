import { dateRangeError, dateRangePresets, toIsoDate } from './date-range';

describe('date-range', () => {
  const presets = (today: Date) => Object.fromEntries(dateRangePresets(today).map((p) => [p.id, p.range]));

  it('hazır aralıklar ayın son gününü ve yıl geçişini doğru hesaplar', () => {
    const p = presets(new Date(2026, 0, 15)); // 15 Ocak 2026

    expect(p['this-month']).toEqual({ start: '2026-01-01', end: '2026-01-31' });
    expect(p['last-month']).toEqual({ start: '2025-12-01', end: '2025-12-31' });
    expect(p['last-30']).toEqual({ start: '2025-12-17', end: '2026-01-15' });
    expect(p['this-year']).toEqual({ start: '2026-01-01', end: '2026-12-31' });
  });

  it('artık yılda şubat 29 gün', () => {
    expect(presets(new Date(2028, 1, 10))['this-month']).toEqual({ start: '2028-02-01', end: '2028-02-29' });
    expect(presets(new Date(2028, 2, 10))['last-month']).toEqual({ start: '2028-02-01', end: '2028-02-29' });
  });

  it('tarihi yerel saate göre yazar (gece yarısından sonra bir gün geri kaymaz)', () => {
    expect(toIsoDate(new Date(2026, 11, 10, 0, 30))).toBe('2026-12-10');
  });

  it('backend ile aynı aralık kuralları', () => {
    expect(dateRangeError({ start: '2026-12-01', end: null })).toBeNull();
    expect(dateRangeError({ start: '2026-12-01', end: '2026-12-01' })).toBeNull();
    expect(dateRangeError({ start: '2026-12-02', end: '2026-12-01' })).toBe('Başlangıç tarihi bitiş tarihinden sonra olamaz');
    expect(dateRangeError({ start: '2024-12-01', end: '2026-12-01' })).toBeNull();
    expect(dateRangeError({ start: '2024-12-01', end: '2026-12-02' })).toBe('Tarih aralığı en fazla 2 yıl olabilir');
  });

  it('29 Şubat + 2 yıl = 28 Şubat (Java LocalDate.plusYears ile aynı)', () => {
    expect(dateRangeError({ start: '2024-02-29', end: '2026-02-28' })).toBeNull();
    expect(dateRangeError({ start: '2024-02-29', end: '2026-03-01' })).not.toBeNull();
  });
});
