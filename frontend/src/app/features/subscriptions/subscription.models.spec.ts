import { daysUntil, relativeDay } from './subscription.models';

describe('abonelik tarih yardımcıları', () => {
  const today = new Date(2026, 11, 11, 23, 30); // saat farkı sonucu değiştirmemeli

  it('takvim günü farkını verir', () => {
    expect(daysUntil('2026-12-11', today)).toBe(0);
    expect(daysUntil('2026-12-12', today)).toBe(1);
    expect(daysUntil('2027-01-10', today)).toBe(30);
    expect(daysUntil('2026-12-10', today)).toBe(-1);
  });

  it('yaz saati geçişinde de tam gün sayar', () => {
    expect(daysUntil('2027-04-01', new Date(2027, 2, 1))).toBe(31);
  });

  it('göreli metin', () => {
    expect(relativeDay(0)).toBe('Bugün');
    expect(relativeDay(1)).toBe('Yarın');
    expect(relativeDay(5)).toBe('5 gün sonra');
    expect(relativeDay(-1)).toBe('İşleniyor');
  });
});
