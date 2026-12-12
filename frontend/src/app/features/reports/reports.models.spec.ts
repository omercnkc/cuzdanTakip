import { resolveReportFilter } from './reports.models';

describe('resolveReportFilter', () => {
  const today = new Date(2026, 11, 12);

  it('parametre yoksa: bu ay, gider, 12 ay', () => {
    expect(resolveReportFilter({}, today)).toEqual({
      startDate: '2026-12-01',
      endDate: '2026-12-31',
      type: 'EXPENSE',
      months: 12,
      period: '2026-12',
      customRange: false,
    });
  });

  it('geçerli parametreler aynen; ay grafikleri aralığın bitiş ayını kullanır', () => {
    const filter = resolveReportFilter({ startDate: '2026-01-01', endDate: '2026-06-30', type: 'INCOME', months: '24' }, today);
    expect(filter).toEqual({
      startDate: '2026-01-01',
      endDate: '2026-06-30',
      type: 'INCOME',
      months: 24,
      period: '2026-06',
      customRange: true,
    });
  });

  it('bozuk değerler varsayılana düşer: ters / 2 yıldan uzun / eksik uç / biçimsiz tarih, bilinmeyen tür ve ay', () => {
    const fallback = { startDate: '2026-12-01', endDate: '2026-12-31', customRange: false };
    for (const range of [
      { startDate: '2026-12-31', endDate: '2026-12-01' },
      { startDate: '2024-01-01', endDate: '2026-12-31' },
      { startDate: '2026-12-01' },
      { startDate: '2026-12-1', endDate: '2026-12-31' },
      { startDate: '2026-13-01', endDate: '2026-12-31' },
    ]) {
      expect(resolveReportFilter(range, today)).toMatchObject(fallback);
    }
    expect(resolveReportFilter({ type: 'XYZ', months: '7' }, today)).toMatchObject({ type: 'EXPENSE', months: 12 });
  });
});
