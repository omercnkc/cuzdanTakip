import { MemberBalance, Settlement } from './group.models';
import { maxPayable, toCents } from './settle';

const balances: MemberBalance[] = [
  { userId: 2, displayName: 'Ayşe', balance: 150, active: true },
  { userId: 3, displayName: 'Can', balance: 50.1, active: true },
  { userId: 1, displayName: 'Ali', balance: -200.1, active: true },
];
const pending = (from: number, to: number, amount: number, status: Settlement['status'] = 'PENDING'): Settlement => ({
  id: from * 10 + to,
  fromUserId: from,
  fromName: '',
  toUserId: to,
  toName: '',
  amount,
  note: null,
  status,
  createdAt: '2026-12-13T10:00:00Z',
  confirmedAt: null,
  canRespond: false,
});

describe('settle', () => {
  it('toCents kayan nokta hatasını yuvarlar', () => {
    expect(toCents(0.1 + 0.2)).toBe(30);
    expect(toCents(-200.1)).toBe(-20010);
  });

  it('maxPayable: min(kalan borcum, alıcının kalan alacağı)', () => {
    expect(maxPayable(1, 2, balances, [])).toBe(15000);
    expect(maxPayable(1, 3, balances, [])).toBe(5010);
  });

  it('maxPayable: onay bekleyenler iki taraftan da düşülür, yanıtlanmışlar düşülmez', () => {
    // borcum 200,10 − 40 = 160,10 ; Ayşe 150 − 40 = 110
    expect(maxPayable(1, 2, balances, [pending(1, 2, 40)])).toBe(11000);
    // Ayşe'ye başkasından gelen 145 bekliyor: kalan alacağı 5
    expect(maxPayable(1, 2, balances, [pending(4, 2, 145)])).toBe(500);
    expect(maxPayable(1, 2, balances, [pending(1, 2, 40, 'REJECTED')])).toBe(15000);
  });

  it('maxPayable: borçlu değilsem ya da alıcı alacaklı değilse 0', () => {
    expect(maxPayable(2, 3, balances, [])).toBe(0);
    expect(maxPayable(1, 1, balances, [])).toBe(0);
    expect(maxPayable(1, 2, balances, [pending(1, 3, 250)])).toBe(0);
  });
});
