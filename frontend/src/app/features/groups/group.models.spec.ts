import { balanceTone, INVITE_CODE_PATTERN, normalizeInviteCode } from './group.models';

describe('group.models', () => {
  it('bakiye tonu: pozitif alacak, negatif borç, kuruş altı ödeşik', () => {
    expect(balanceTone(150)).toBe('receivable');
    expect(balanceTone(0.01)).toBe('receivable');
    expect(balanceTone(-0.01)).toBe('owed');
    expect(balanceTone(0)).toBe('settled');
    expect(balanceTone(0.004)).toBe('settled');
    expect(balanceTone(-0.004)).toBe('settled');
  });

  it('davet kodu: boşluk ve tire atılır, büyük harfe çevrilir; alfabe I, O, 0, 1 içermez', () => {
    expect(normalizeInviteCode(' abcd-2345 ')).toBe('ABCD2345');
    expect(normalizeInviteCode('ab cd 23 45')).toBe('ABCD2345');
    expect(INVITE_CODE_PATTERN.test('ABCD2345')).toBe(true);
    expect(INVITE_CODE_PATTERN.test('ABCD234')).toBe(false);
    expect(INVITE_CODE_PATTERN.test('ABCDO234')).toBe(false);
    expect(INVITE_CODE_PATTERN.test('ABCD1234')).toBe(false);
  });
});
