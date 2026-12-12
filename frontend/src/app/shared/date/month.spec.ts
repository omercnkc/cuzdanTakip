import { formatPeriod, isValidPeriod, periodRange, shiftPeriod, toPeriod } from './month';

describe('month', () => {
  it('toPeriod yerel tarihin ayını verir', () => {
    expect(toPeriod(new Date(2026, 11, 31, 23, 59))).toBe('2026-12');
    expect(toPeriod(new Date(2027, 0, 1))).toBe('2027-01');
  });

  it.each([
    ['2026-12', 1, '2027-01'],
    ['2026-01', -1, '2025-12'],
    ['2026-03', -14, '2025-01'],
    ['2026-05', 0, '2026-05'],
  ])('shiftPeriod(%s, %i) → %s', (period, months, expected) => {
    expect(shiftPeriod(period, months)).toBe(expected);
  });

  it('isValidPeriod yalnızca YYYY-MM kabul eder', () => {
    expect(isValidPeriod('2026-12')).toBe(true);
    for (const bad of ['2026-13', '2026-00', '2026-1', '26-12', '2026-12-01', '', null, undefined]) {
      expect(isValidPeriod(bad)).toBe(false);
    }
  });

  it('formatPeriod Türkçe ay adı', () => {
    expect(formatPeriod('2026-12')).toBe('Aralık 2026');
    expect(formatPeriod('2027-01')).toBe('Ocak 2027');
  });

  it('periodRange ayın ilk ve son günü; şubat ve artık yıl dahil', () => {
    expect(periodRange('2026-12')).toEqual({ startDate: '2026-12-01', endDate: '2026-12-31' });
    expect(periodRange('2026-02')).toEqual({ startDate: '2026-02-01', endDate: '2026-02-28' });
    expect(periodRange('2028-02')).toEqual({ startDate: '2028-02-01', endDate: '2028-02-29' });
    expect(periodRange('2026-04').endDate).toBe('2026-04-30');
  });
});
