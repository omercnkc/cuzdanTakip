import { Bill } from '../bills/bill.models';
import { Subscription } from '../subscriptions/subscription.models';
import { upcomingPayments } from './dashboard.models';

const cat = { id: 5, name: 'Fatura', icon: 'bi-receipt', color: '#EAB308' };
const bill = (id: number, dueDate: string, status: Bill['status'] = 'PENDING'): Bill => ({
  id, name: `Fatura ${id}`, category: cat, amount: 100, dueDate, dueDay: 1, status, recurrence: 'NONE',
  paidDate: null, paidAmount: null, paidTransactionId: null,
});
const sub = (id: number, nextBillingDate: string): Subscription => ({
  id, name: `Abonelik ${id}`, category: cat, amount: 50, currency: 'TRY', billingCycle: 'MONTHLY',
  startDate: '2026-01-01', nextBillingDate, endDate: null, reminderDaysBefore: 3, autoCreateExpense: true,
  status: 'ACTIVE', monthlyCost: 50,
});

describe('upcomingPayments', () => {
  const today = new Date(2026, 11, 12);

  it('abonelik ve faturaları tarihe göre birleştirir; aynı günde fatura önce', () => {
    const rows = upcomingPayments([sub(1, '2026-12-14'), sub(2, '2026-12-12')], [bill(7, '2026-12-14'), bill(8, '2026-12-09', 'OVERDUE')], today);
    expect(rows.map((r) => `${r.kind}:${r.id}`)).toEqual(['bill:8', 'subscription:2', 'bill:7', 'subscription:1']);
    expect(rows.map((r) => r.link)).toEqual(['/bills', '/subscriptions', '/bills', '/subscriptions']);
  });

  it('rozetler: gecikmiş fatura kırmızı, bugünkü abonelik sarı, uzak abonelik yeşil', () => {
    const rows = upcomingPayments([sub(1, '2026-12-12'), sub(2, '2026-12-13'), sub(3, '2026-12-18')], [bill(8, '2026-12-09')], today);
    expect(rows.map((r) => [r.label, r.tone])).toEqual([
      ['3 gün gecikti', 'danger'],
      ['Bugün yenilenir', 'warning'],
      ['Yarın yenilenir', 'warning'],
      ['6 gün sonra', 'success'],
    ]);
  });
});
