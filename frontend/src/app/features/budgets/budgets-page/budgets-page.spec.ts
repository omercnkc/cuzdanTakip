import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY } from '../../../shared/date/date-range';
import { BudgetStatus } from '../budget.models';
import { BudgetsPage } from './budgets-page';

registerLocaleData(localeTr);

const market = { id: 5, name: 'Market', icon: 'bi-cart', color: '#F97316' };
const fun = { id: 8, name: 'Eğlence', icon: 'bi-controller', color: '#EC4899' };
const transport = { id: 6, name: 'Ulaşım', icon: 'bi-bus-front', color: '#0EA5E9' };
const status = (overrides: Partial<BudgetStatus>): BudgetStatus => ({
  id: 1,
  category: null,
  period: '2026-12',
  limitAmount: 20000,
  alertThreshold: 80,
  spent: 13000,
  remaining: 7000,
  percent: 65,
  level: 'NORMAL',
  ...overrides,
});
const december: BudgetStatus[] = [
  status({ id: 1 }),
  status({ id: 2, category: fun, limitAmount: 1000, spent: 1200, remaining: -200, percent: 120, level: 'EXCEEDED' }),
  status({ id: 3, category: market, limitAmount: 5000, spent: 4250.5, remaining: 749.5, percent: 85, level: 'WARNING' }),
  status({ id: 4, category: transport, limitAmount: 1500, spent: 300, remaining: 1200, percent: 20, level: 'NORMAL', alertThreshold: 90 }),
];

describe('BudgetsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const text = (scope: Element, selector: string) => scope.querySelector(selector)!.textContent!.replace(/\s+/g, ' ').trim();
  const card = (name: string) => el().querySelector<HTMLElement>(`article[aria-label="${name}"]`)!;
  const bar = (scope: Element) => scope.querySelector<HTMLElement>('.progress-bar')!;
  const button = (scope: Element, label: string) =>
    [...scope.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent!.includes(label) || b.getAttribute('aria-label')?.startsWith(label),
    );
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const flushStatus = (period: string, data: BudgetStatus[]) =>
    http.expectOne(`/api/budgets/status?period=${period}`).flush(data);
  const open = async (url = '/budgets', period = '2026-12', data = december) => {
    await harness.navigateByUrl(url);
    await settle();
    flushStatus(period, data);
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'budgets', component: BudgetsPage }], withComponentInputBinding()),
        { provide: TODAY, useValue: () => new Date(2026, 11, 11) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('toplam bütçe üstte: harcanan / limit, yüzde, kalan, yeşil çubuk', async () => {
    await open();

    const total = el().querySelector<HTMLElement>('[data-testid=total]')!;
    expect(text(total, '[data-testid=spent]')).toBe('13.000,00 ₺');
    expect(total.textContent).toContain('/ 20.000,00 ₺');
    expect(text(total, '[data-testid=percent]')).toBe('%65');
    expect(text(total, '[data-testid=remaining]')).toBe('Kalan 7.000,00 ₺');
    expect(bar(total).classList).toContain('bg-success');
    expect(bar(total).style.width).toBe('65%');
    expect(text(el(), '[data-testid=month-label]')).toBe('Aralık 2026');
  });

  it('kategori çubukları seviyeye göre renkli; aşımda çubuk dolu, kırmızı ve aşım tutarı', async () => {
    await open();

    const names = [...el().querySelectorAll('article')].map((a) => a.getAttribute('aria-label'));
    expect(names).toEqual(['Eğlence', 'Market', 'Ulaşım']);

    expect(bar(card('Eğlence')).classList).toContain('bg-danger');
    expect(bar(card('Eğlence')).style.width).toBe('100%');
    expect(text(card('Eğlence'), '[data-testid=percent]')).toBe('%120');
    expect(text(card('Eğlence'), '[data-testid=remaining]')).toBe('200,00 ₺ aşıldı');

    expect(bar(card('Market')).classList).toContain('bg-warning');
    expect(text(card('Market'), '[data-testid=spent]')).toBe('4.250,50 ₺ / 5.000,00 ₺');
    expect(text(card('Market'), '[data-testid=remaining]')).toBe('Kalan 749,50 ₺');

    expect(bar(card('Ulaşım')).classList).toContain('bg-success');
    expect(card('Ulaşım').querySelector<HTMLElement>('.threshold-mark')!.style.left).toBe('90%');
    expect(text(el(), '[data-testid=exceeded-count]')).toBe('1 kategori aşıldı');
  });

  it('ay seçici ?period ile URL\'ye yazar; bu aya dönünce parametre kalkar', async () => {
    await open();

    button(el(), 'Önceki ay')!.click();
    await settle();
    expect(router.url).toBe('/budgets?period=2026-11');
    flushStatus('2026-11', []);
    await settle();
    expect(text(el(), '[data-testid=month-label]')).toBe('Kasım 2026');

    button(el(), 'Bu ay')!.click();
    await settle();
    expect(router.url).toBe('/budgets');
    flushStatus('2026-12', december);
  });

  it('geçersiz ?period bu aya düşer', async () => {
    await open('/budgets?period=2026-13');
    expect(text(el(), '[data-testid=month-label]')).toBe('Aralık 2026');
  });

  it('boş ay: ekleme çağrısı ve önceki ayı kopyalama kısayolu', async () => {
    await open('/budgets?period=2027-01', '2027-01', []);

    expect(el().textContent).toContain('Bu ay için bütçe yok');
    expect(button(el(), 'ya da Aralık 2026 bütçelerini kopyala')).toBeDefined();
  });

  it('geçen ayı kopyala: önceki aydan seçili aya kopyalar, sonucu bildirir ve listeyi yeniler', async () => {
    await open('/budgets?period=2027-01', '2027-01', []);
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');

    button(el(), 'Geçen ayı kopyala')!.click();
    await settle();
    const request = http.expectOne({ method: 'POST', url: '/api/budgets/copy?from=2026-12&to=2027-01' });
    request.flush({ copied: 3, skipped: 1, budgets: [] });
    await settle();

    expect(success).toHaveBeenCalledWith(
      'Aralık 2026 ayından 3 bütçe kopyalandı',
      '1 bütçe bu ayda zaten olduğu ya da kategorisi pasif olduğu için atlandı.',
    );
    flushStatus('2027-01', december);
  });

  it('kopyalanacak bir şey yoksa bilgi verir, yeniden yüklemez', async () => {
    await open();
    const info = vi.spyOn(TestBed.inject(ToastService), 'info');

    button(el(), 'Geçen ayı kopyala')!.click();
    await settle();
    http.expectOne({ method: 'POST', url: '/api/budgets/copy?from=2026-11&to=2026-12' }).flush({ copied: 0, skipped: 0, budgets: [] });
    await settle();

    expect(info).toHaveBeenCalledWith('Kasım 2026 için bütçe yok', expect.any(String));
    http.expectNone('/api/budgets/status?period=2026-12');
  });

  it('toplam bütçe yoksa "Toplam bütçe belirle" kısayolu modalı toplam seçili açar', async () => {
    await open('/budgets', '2026-12', december.slice(1));

    expect(el().querySelector('[data-testid=total]')).toBeNull();
    button(el(), 'Toplam bütçe belirle')!.click();
    await settle();

    http.expectOne('/api/categories?type=EXPENSE').flush([]);
    await settle();
    expect(el().querySelector<HTMLInputElement>('#budget-scope-TOTAL')!.checked).toBe(true);
  });

  it('sil onaydan sonra DELETE gönderir ve yeniler', async () => {
    await open();
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);

    button(card('Market'), 'Sil')!.click();
    await settle();
    expect(ask).toHaveBeenCalledWith(expect.objectContaining({ message: 'Market bütçesi (Aralık 2026) silinecek. Harcamalar silinmez.' }));
    http.expectOne({ method: 'DELETE', url: '/api/budgets/3' }).flush(null);
    await settle();
    flushStatus('2026-12', december);
  });

  it('yükleme hatasında tekrar dene', async () => {
    await harness.navigateByUrl('/budgets');
    await settle();
    http.expectOne('/api/budgets/status?period=2026-12').flush(null, { status: 500, statusText: 'Server Error' });
    await settle();

    expect(el().textContent).toContain('Bütçeler yüklenemedi.');
    button(el(), 'Tekrar dene')!.click();
    await settle();
    flushStatus('2026-12', december);
  });
});
