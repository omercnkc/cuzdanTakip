import { dueBadge } from './bill.models';

describe('dueBadge', () => {
  const today = new Date(2026, 11, 11);

  it.each([
    ['2026-12-08', '3 gün gecikti', 'danger'],
    ['2026-12-10', '1 gün gecikti', 'danger'],
    ['2026-12-11', 'Bugün son gün', 'danger'],
    ['2026-12-12', 'Yarın son gün', 'warning'],
    ['2026-12-14', '3 gün kaldı', 'warning'],
    ['2026-12-15', '4 gün kaldı', 'success'],
    ['2027-01-11', '31 gün kaldı', 'success'],
  ])('%s → %s (%s)', (dueDate, label, tone) => {
    expect(dueBadge(dueDate, today)).toEqual({ label, tone });
  });
});
