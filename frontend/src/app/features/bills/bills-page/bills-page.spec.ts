import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpRequest } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY } from '../../../shared/date/date-range';
import { PageResponse } from '../../../shared/models/page-response.model';
import { Bill } from '../bill.models';
import { BillsPage } from './bills-page';

registerLocaleData(localeTr);

const category = { id: 12, name: 'Faturalar', icon: 'bi-receipt', color: '#F59E0B' };
const bill = (overrides: Partial<Bill>): Bill => ({
  id: 1,
  name: 'Elektrik',
  category,
  amount: 850.4,
  dueDate: '2026-12-11',
  dueDay: 11,
  status: 'PENDING',
  recurrence: 'NONE',
  paidDate: null,
  paidAmount: null,
  paidTransactionId: null,
  ...overrides,
});
const pageOf = (content: Bill[], totalElements = content.length): PageResponse<Bill> => ({
  content,
  page: 0,
  size: 20,
  totalElements,
  totalPages: Math.max(1, Math.ceil(totalElements / 20)),
  first: true,
  last: true,
});

const pending = pageOf([
  bill({ id: 1 }),
  bill({ id: 2, name: 'İnternet', amount: 399, dueDate: '2026-12-13', dueDay: 13, recurrence: 'MONTHLY' }),
  bill({ id: 3, name: 'Su', amount: 210, dueDate: '2026-12-25', dueDay: 25 }),
]);

describe('BillsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const names = () => [...el().querySelectorAll('[data-testid=name]')].map((n) => n.textContent!.trim());
  const row = (name: string) =>
    [...el().querySelectorAll<HTMLElement>('tbody tr')].find((r) => r.querySelector('[data-testid=name]')!.textContent!.trim() === name)!;
  const badge = (name: string) => row(name).querySelector<HTMLElement>('[data-testid=due]');
  const button = (scope: HTMLElement, label: string) =>
    [...scope.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent!.includes(label) || b.getAttribute('aria-label')?.startsWith(label),
    );
  const tab = (label: string) => [...el().querySelectorAll<HTMLButtonElement>('[role=tab]')].find((t) => t.textContent!.includes(label))!;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const isCount = (r: HttpRequest<unknown>) => r.url === '/api/bills' && r.params.get('size') === '1';
  const isList = (r: HttpRequest<unknown>) => r.method === 'GET' && r.url === '/api/bills' && r.params.get('size') !== '1';
  const flushList = (data: PageResponse<Bill>) => {
    const request = http.expectOne(isList);
    request.flush(data);
    return request.request.params;
  };
  const flushCount = (overdue: number) => http.expectOne(isCount).flush(pageOf([], overdue));
  const open = async (url = '/bills', data = pending, overdue = 2) => {
    await harness.navigateByUrl(url);
    await settle();
    const params = flushList(data);
    flushCount(overdue);
    await settle();
    return params;
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'bills', component: BillsPage }], withComponentInputBinding()),
        { provide: TODAY, useValue: () => new Date(2026, 11, 11) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('varsayılan bekleyen sekmesi: son ödemeye göre artan istenir, kalan gün rozetleri renkli', async () => {
    const params = await open();

    expect(params.get('status')).toBe('PENDING');
    expect(params.get('sort')).toBe('dueDate,asc');
    expect(tab('Bekleyen').classList).toContain('active');
    expect(names()).toEqual(['Elektrik', 'İnternet', 'Su']);

    expect(badge('Elektrik')!.textContent!.trim()).toBe('Bugün son gün');
    expect(badge('Elektrik')!.classList).toContain('text-bg-danger');
    expect(badge('İnternet')!.textContent!.trim()).toBe('2 gün kaldı');
    expect(badge('İnternet')!.classList).toContain('text-bg-warning');
    expect(badge('Su')!.textContent!.trim()).toBe('14 gün kaldı');
    expect(badge('Su')!.classList).toContain('text-bg-success');

    expect(row('İnternet').textContent).toContain('Her ay 13. gün');
    expect(row('Elektrik').textContent).not.toContain('Her ay');
    expect(row('Elektrik').querySelector('[data-testid=amount]')!.textContent!.trim()).toBe('850,40 ₺');
  });

  it('gecikmiş sayısı sekmede kırmızı rozet', async () => {
    await open();
    expect(el().querySelector('[data-testid=overdue-count]')!.textContent!.trim()).toBe('2');
  });

  it('gecikmiş fatura yoksa rozet gösterilmez', async () => {
    await open('/bills', pending, 0);
    expect(el().querySelector('[data-testid=overdue-count]')).toBeNull();
  });

  it('?status=OVERDUE gecikmişleri ister; rozet gecikme gününü gösterir', async () => {
    const params = await open('/bills?status=OVERDUE', pageOf([bill({ id: 4, name: 'Doğalgaz', dueDate: '2026-12-08', status: 'OVERDUE' })]));

    expect(params.get('status')).toBe('OVERDUE');
    expect(tab('Gecikmiş').classList).toContain('active');
    expect(badge('Doğalgaz')!.textContent!.trim()).toBe('3 gün gecikti');
    expect(button(row('Doğalgaz'), 'Öde')).toBeDefined();
  });

  it('ödenmiş sekmesi: en son ödenen önce, ödeme tarihi ve ödenen tutar; yalnızca sil', async () => {
    await open();

    tab('Ödenmiş').click();
    await settle();
    expect(router.url).toBe('/bills?status=PAID&sort=paidDate,desc');
    const params = flushList(
      pageOf([
        bill({ id: 5, name: 'Elektrik', status: 'PAID', dueDate: '2026-11-11', paidDate: '2026-11-09', paidAmount: 820, paidTransactionId: 70 }),
        bill({ id: 6, name: 'Su', amount: 210, status: 'PAID', dueDate: '2026-11-25', paidDate: '2026-11-20', paidAmount: 210 }),
      ]),
    );
    await settle();

    expect(params.get('status')).toBe('PAID');
    expect(params.get('sort')).toBe('paidDate,desc');
    const elektrik = row('Elektrik');
    expect(elektrik.textContent).toContain('9 Kas 2026');
    expect(elektrik.querySelector('[data-testid=amount] .fw-semibold')!.textContent!.trim()).toBe('820,00 ₺');
    expect(elektrik.querySelector('[data-testid=amount] .small')!.textContent!.trim()).toBe('Fatura: 850,40 ₺');
    expect(row('Su').querySelector('[data-testid=amount]')!.textContent!.trim()).toBe('210,00 ₺');
    expect(badge('Elektrik')).toBeNull();
    expect(button(elektrik, 'Öde')).toBeUndefined();
    expect(button(elektrik, 'Düzenle')).toBeUndefined();
    expect(button(elektrik, 'Sil')).toBeDefined();

    // Bekleyene dönünce sıralama varsayılana döner, URL temizlenir
    tab('Bekleyen').click();
    await settle();
    expect(router.url).toBe('/bills');
    expect(flushList(pending).get('sort')).toBe('dueDate,asc');
  });

  it('son ödeme tarihi aralığı URL\'den isteğe gider ve sekme değişince korunur', async () => {
    const params = await open('/bills?startDate=2026-12-01&endDate=2026-12-31&page=2');
    expect(params.get('startDate')).toBe('2026-12-01');
    expect(params.get('endDate')).toBe('2026-12-31');
    expect(button(el(), 'Temizle')).toBeDefined();

    tab('Gecikmiş').click();
    await settle();
    expect(router.url).toBe('/bills?startDate=2026-12-01&endDate=2026-12-31&status=OVERDUE');
    flushList(pageOf([]));
    await settle();
    expect(el().textContent).toContain('Bu tarih aralığında fatura yok');
  });

  it('boş bekleyen listesi ekleme çağrısı gösterir', async () => {
    await open('/bills', pageOf([]), 0);
    expect(el().textContent).toContain('Bekleyen fatura yok');
    expect(el().textContent).toContain('Elektrik, su, internet gibi faturalarını ekle');
  });

  it('öde: modal açılır, ödeme sonrası gelecek ay bildirilir; liste ve gecikmiş sayısı yenilenir', async () => {
    await open();
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');

    button(row('İnternet'), 'Öde')!.click();
    await settle();
    const modal = el().querySelector<HTMLElement>('app-bill-pay-modal')!;
    expect(modal.textContent).toContain('gelecek ayın faturası otomatik açılır');
    modal.querySelector('form')!.dispatchEvent(new Event('submit'));
    await settle();

    const request = http.expectOne({ method: 'POST', url: '/api/bills/2/pay' });
    expect(request.request.body).toEqual({ paidAmount: '399.00', paidDate: '2026-12-11', paymentMethod: null });
    request.flush({
      bill: bill({ id: 2, name: 'İnternet', status: 'PAID' }),
      transactionId: 71,
      nextBill: bill({ id: 8, name: 'İnternet', dueDate: '2027-01-13' }),
    });
    await settle();

    expect(success).toHaveBeenCalledWith('"İnternet" ödendi', 'Gelecek ayın faturası açıldı (son gün 13 Ocak).');
    expect(el().querySelector('app-bill-pay-modal')).toBeNull();
    flushList(pending);
    flushCount(1);
  });

  it('ödenmiş faturayı silerken gider kaydının kaldığı söylenir; onaydan sonra DELETE', async () => {
    await open('/bills?status=PAID', pageOf([bill({ id: 5, status: 'PAID', paidDate: '2026-12-01', paidAmount: 850.4 })]));
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(false);

    button(row('Elektrik'), 'Sil')!.click();
    await settle();
    expect(ask).toHaveBeenCalledWith(
      expect.objectContaining({ message: expect.stringContaining('gider kaydı Giderler ekranında kalır'), danger: true }),
    );
    http.expectNone({ method: 'DELETE' });

    ask.mockResolvedValue(true);
    button(row('Elektrik'), 'Sil')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/bills/5' }).flush(null);
    await settle();
    flushList(pageOf([]));
    flushCount(0);
  });

  it('ekle modalı açılınca gider kategorileri yüklenir', async () => {
    await open();

    button(el(), 'Fatura ekle')!.click();
    await settle();

    expect(el().querySelector('app-bill-form-modal')).not.toBeNull();
    http.expectOne('/api/categories?type=EXPENSE&includeInactive=true').flush([]);
  });
});
