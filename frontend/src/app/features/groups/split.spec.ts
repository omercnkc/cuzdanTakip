import {
  centsToDecimal,
  equalSplit,
  exactStatus,
  parseCents,
  parsePercent,
  percentageSplit,
  percentStatus,
} from './split';

describe('split', () => {
  it('parseCents: virgül ve nokta kabul edilir, en fazla 2 ondalık; boş 0, geçersiz null', () => {
    expect(parseCents('12,5')).toBe(1250);
    expect(parseCents('12.05')).toBe(1205);
    expect(parseCents(' 100 ')).toBe(10000);
    expect(parseCents('')).toBe(0);
    expect(parseCents(null)).toBe(0);
    expect(parseCents('1.234')).toBeNull();
    expect(parseCents('1.250,50')).toBeNull();
    expect(parseCents('-5')).toBeNull();
    expect(parseCents('abc')).toBeNull();
  });

  it('parsePercent: baz puan, 0–100 arası', () => {
    expect(parsePercent('33,33')).toBe(3333);
    expect(parsePercent('100')).toBe(10000);
    expect(parsePercent('100,01')).toBeNull();
    expect(parsePercent('12,345')).toBeNull();
  });

  it('centsToDecimal: backend biçimi', () => {
    expect(centsToDecimal(1250)).toBe('12.50');
    expect(centsToDecimal(5)).toBe('0.05');
    expect(centsToDecimal(-305)).toBe('-3.05');
  });

  it('equalSplit: 100 ₺ / 3 → 33,33 + 33,33 + 33,34; artan kuruş ödeyene', () => {
    const shares = equalSplit(10000, [1, 2, 3], 2);
    expect([...shares.entries()]).toEqual([[1, 3333], [2, 3334], [3, 3333]]);
  });

  it('equalSplit: ödeyen paylaşmıyorsa artan kuruş ilk kişiye; kimse yoksa ya da tutar 0 ise boş', () => {
    expect([...equalSplit(1000, [4, 5, 6], 9).values()]).toEqual([334, 333, 333]);
    expect(equalSplit(1000, [], 1).size).toBe(0);
    expect(equalSplit(0, [1, 2], 1).size).toBe(0);
  });

  it('percentageSplit: her pay aşağı yuvarlanır, kalan kuruş ödeyene; toplam %100 değilse boş', () => {
    const portions = [
      { userId: 1, basisPoints: 3333 },
      { userId: 2, basisPoints: 3333 },
      { userId: 3, basisPoints: 3334 },
    ];
    // 10 ₺: 3,333 → 3,33 · 3,33 · 3,334 → 3,33 = 9,99; 1 kuruş ödeyene (3)
    expect([...percentageSplit(1000, portions, 3).values()]).toEqual([333, 333, 334]);
    expect(percentageSplit(1000, portions.slice(0, 2), 1).size).toBe(0);
  });

  it('exactStatus / percentStatus: kalan ve denge', () => {
    expect(exactStatus(10000, [5000, 4000])).toEqual({ unit: 'cents', allocated: 9000, remaining: 1000, balanced: false });
    expect(exactStatus(10000, [6000, 5000]).remaining).toBe(-1000);
    expect(exactStatus(10000, [5000, 5000]).balanced).toBe(true);
    expect(exactStatus(0, []).balanced).toBe(false);
    expect(percentStatus([5000, 5000]).balanced).toBe(true);
    expect(percentStatus([5000, 4000])).toEqual({ unit: 'percent', allocated: 9000, remaining: 1000, balanced: false });
  });
});
