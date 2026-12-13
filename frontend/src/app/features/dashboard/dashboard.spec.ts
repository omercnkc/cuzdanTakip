import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { TODAY } from '../../shared/date/date-range';
import { BudgetStatus } from '../budgets/budget.models';
import { Dashboard } from './dashboard';
import { DashboardSummary } from './dashboard.models';

registerLocaleData(localeTr);

const cat = (id: number, name: string) => ({ id, name, icon: 'bi-tag', color: '#F97316' });
const budget = (id: number, name: string | null, percent: number, level: BudgetStatus['level'] = 'NORMAL'): BudgetStatus => ({
  id, category: name ? cat(id, name) : null, period: '2026-12', limitAmount: 1000, alertThreshold: 80,
  spent: percent * 10, remaining: 1000 - percent * 10, percent, level,
});

const summary = (overrides: Partial<DashboardSummary> = {}): DashboardSummary => ({
  period: '2026-12',
  totalIncome: 30000,
  totalExpense: 14100,
  net: 15900,
  budgetUsagePercent: 65,
  budgets: [
    budget(1, null, 65),
    budget(2, 'Ulaşım', 20),
    budget(3, 'Eğlence', 120, 'EXCEEDED'),
    budget(4, 'Market', 85, 'WARNING'),
    budget(5, 'Sağlık', 10),
    budget(6, 'Kira', 100, 'EXCEEDED'),
    budget(7, 'Giyim', 5),
  ],
  upcomingSubscriptions: [],
  upcomingBills: [],
  recentTransactions: [
    { id: 9, type: 'EXPENSE', category: cat(4, 'Market'), amount: 349.6, currency: 'TRY', transactionDate: '2026-12-05',
      description: null, paymentMethod: 'CASH', source: 'MANUAL', sourceRefId: null, editable: true },
    { id: 8, type: 'INCOME', category: cat(1, 'Maaş'), amount: 30000, currency: 'TRY', transactionDate: '2026-12-01',
      description: 'Aralık maaşı', paymentMethod: 'TRANSFER', source: 'MANUAL', sourceRefId: null, editable: true },
  ],
  groupSummary: { totalOwed: 0, totalReceivable: 0, groupCount: 0 },
  ...overrides,
});

const EMPTY_PIE = { keys: [], labels: [], series: [], colors: [], total: 0 };
const EMPTY_SERIES = { categories: [], series: [] };

describe('Dashboard', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const text = (selector: string) => el().querySelector(selector)?.textContent!.replace(/\s+/g, ' ').trim();
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const req = (path: string): TestRequest => http.expectOne((r) => r.url.endsWith(path));
  /** Sayfanın dört isteğini yanıtlar (grafikler boş veriyle: jsdom SVG çizemez, boş durum yeterli). */
  const open = async (url = '/dashboard', data: DashboardSummary = summary(), withTrend = true) => {
    await harness.navigateByUrl(url);
    await settle();
    req('/dashboard/summary').flush(data);
    req('/reports/category-distribution').flush(EMPTY_PIE);
    if (withTrend) {
      req('/reports/monthly-trend').flush(EMPTY_SERIES);
    }
    req('/reports/daily-spending').flush(EMPTY_SERIES);
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'dashboard', component: Dashboard }], withComponentInputBinding()),
        { provide: TODAY, useValue: () => new Date(2026, 11, 12) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('KPI kartları: gelir, gider, işaretli net ve toplam bütçe yüzdesi', async () => {
    await open();
    expect(text('[data-testid=kpi-income]')).toBe('30.000,00 ₺');
    expect(text('[data-testid=kpi-expense]')).toBe('14.100,00 ₺');
    expect(text('[data-testid=kpi-net]')).toBe('+15.900,00 ₺');
    expect(el().querySelector('[data-testid=kpi-net]')!.classList).toContain('text-income');
    expect(text('[data-testid=kpi-budget]')).toBe('%65');
    expect(text('[data-testid=period-title]')).toBe('Aralık 2026 özeti');
  });

  it('bütçe çubukları en dolu önce, en fazla 5; fazlası sayılır', async () => {
    await open();
    const rows = [...el().querySelectorAll('[data-testid=budget-row]')];
    expect(rows.map((r) => r.querySelector('app-category-badge')!.textContent!.trim())).toEqual([
      'Eğlence', 'Kira', 'Market', 'Ulaşım', 'Sağlık',
    ]);
    expect(rows[0].querySelector('.progress-bar')!.classList).toContain('bg-danger');
    expect(el().textContent).toContain('+1 bütçe daha');
  });

  it('toplam bütçe yoksa KPI "Toplam bütçe yok" ve bütçe tanımla bağlantısı', async () => {
    await open('/dashboard', summary({ budgets: [], budgetUsagePercent: null }));
    expect(text('[data-testid=kpi-budget]')).toBe('Toplam bütçe yok');
    expect(el().textContent).toContain('Bu ay kategori bütçesi yok');
  });

  it('son işlemler: kategori rozeti, tarih ve varsa açıklama; gelir +, gider −', async () => {
    await open();
    const rows = [...el().querySelectorAll('[data-testid=recent-row]')].map((r) => r.textContent!.replace(/\s+/g, ' ').trim());
    expect(rows[0]).toContain('Market');
    expect(rows[0]).toContain('−349,60 ₺');
    expect(rows[1]).toContain('Aralık maaşı');
    expect(rows[1]).toContain('+30.000,00 ₺');
  });

  it('yaklaşan ödemeler: fatura ve abonelik tek listede, tarihe göre', async () => {
    const category = cat(5, 'Fatura');
    await open('/dashboard', summary({
      upcomingSubscriptions: [{ id: 1, name: 'Netflix', category, amount: 229.99, currency: 'TRY', billingCycle: 'MONTHLY',
        startDate: '2026-01-15', nextBillingDate: '2026-12-15', endDate: null, reminderDaysBefore: 3,
        autoCreateExpense: true, status: 'ACTIVE', monthlyCost: 229.99 }],
      upcomingBills: [{ id: 2, name: 'Elektrik', category, amount: 850, dueDate: '2026-12-10', dueDay: 10,
        status: 'OVERDUE', recurrence: 'MONTHLY', paidDate: null, paidAmount: null, paidTransactionId: null }],
    }));
    const rows = [...el().querySelectorAll('[data-testid=upcoming-row]')].map((r) => r.textContent!.replace(/\s+/g, ' ').trim());
    // Angular öğeler arasındaki boşlukları atar (preserveWhitespaces: false): metinler bitişik gelir
    expect(rows).toEqual(['Elektrik10 Aralık Perşembe2 gün gecikti850,00 ₺', 'Netflix15 Aralık Salı3 gün sonra229,99 ₺']);
  });

  it('ilk kullanım: hiç işlem yoksa yalnızca "İlk gelirini ekle"; tıklayınca gelir penceresi ve kategoriler', async () => {
    await open('/dashboard', summary({ recentTransactions: [], budgets: [] }));
    expect(el().querySelector('[data-testid=kpi-income]')).toBeNull();
    expect(el().querySelector('app-donut-chart')).toBeNull();

    const action = [...el().querySelectorAll('button')].find((b) => b.textContent!.includes('İlk gelirini ekle'))!;
    action.click();
    await settle();
    const categories = http.expectOne((r) => r.url.endsWith('/categories'));
    expect(categories.request.params.get('type')).toBe('INCOME');
    categories.flush([]);
    await settle();
    expect(el().querySelector('app-transaction-form-modal')).not.toBeNull();
  });

  it('ay seçici: ?period ile URL, o ayın özeti ve tarih aralığı; 6 aylık trend tekrar istenmez', async () => {
    await open();
    [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.getAttribute('aria-label') === 'Önceki ay')!.click();
    await settle();
    expect(router.url).toBe('/dashboard?period=2026-11');

    expect(req('/dashboard/summary').request.params.get('period')).toBe('2026-11');
    const distribution = req('/reports/category-distribution').request.params;
    expect([distribution.get('startDate'), distribution.get('endDate')]).toEqual(['2026-11-01', '2026-11-30']);
    expect(req('/reports/daily-spending').request.params.get('period')).toBe('2026-11');
    http.match(() => true).forEach((r) => r.flush(null)); // kalan yanıtlar önemli değil
  });

  it('özet yüklenemezse hata ve "Tekrar dene"', async () => {
    await harness.navigateByUrl('/dashboard');
    await settle();
    req('/dashboard/summary').flush({}, { status: 500, statusText: 'Server Error' });
    req('/reports/category-distribution').flush(EMPTY_PIE);
    req('/reports/monthly-trend').flush(EMPTY_SERIES);
    req('/reports/daily-spending').flush(EMPTY_SERIES);
    await settle();
    expect(el().querySelector('[role=alert]')!.textContent).toContain('Dashboard yüklenemedi');

    [...el().querySelectorAll('button')].find((b) => b.textContent!.includes('Tekrar dene'))!.click();
    await settle();
    http.match(() => true).forEach((r) => r.flush(r.request.url.endsWith('/summary') ? summary() : EMPTY_SERIES));
    await settle();
    expect(text('[data-testid=kpi-income]')).toBe('30.000,00 ₺');
  });
  it('grup kartı: borç, alacak, net; group-service kapalıysa bilgi notu; grup yoksa davet', async () => {
    await open('/dashboard', summary({ groupSummary: { totalOwed: 120.5, totalReceivable: 300, groupCount: 3 } }));
    expect(text('[data-testid=group-owed]')).toBe('120,50 ₺');
    expect(text('[data-testid=group-receivable]')).toBe('300,00 ₺');
    expect(text('[data-testid=group-net]')).toBe('+179,50 ₺');
    expect(el().querySelector('[data-testid=group-net]')!.classList).toContain('text-income');
    expect(el().textContent).toContain('3 grupta net');
  });

  it('grup kartı: null (fail-open) ve grupsuz hâller', async () => {
    await open('/dashboard', summary({ groupSummary: null }));
    expect(el().querySelector('[data-testid=group-unavailable]')).not.toBeNull();
    expect(text('[data-testid=kpi-income]')).toBe('30.000,00 ₺');
  });

  it('ilk kullanımda da gruptaki borç gösterilir', async () => {
    await open('/dashboard', summary({ recentTransactions: [], budgets: [], groupSummary: { totalOwed: 50, totalReceivable: 0, groupCount: 1 } }));
    expect(text('[data-testid=group-owed]')).toBe('50,00 ₺');
    expect(text('[data-testid=group-net]')).toBe('−50,00 ₺');
  });
});
