import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { TODAY } from '../../../shared/date/date-range';
import { Category, Transaction, TransactionListResponse } from '../transaction.models';
import { TransactionsPage } from './transactions-page';

const categories: Category[] = [
  { id: 4, name: 'Market', type: 'EXPENSE', icon: 'bi-cart', color: '#F97316', system: true, active: true },
  { id: 11, name: 'Grup Harcaması', type: 'EXPENSE', icon: 'bi-people', color: '#14B8A6', system: true, active: true },
  { id: 30, name: 'Eski Hobi', type: 'EXPENSE', icon: 'bi-tag', color: '#000000', system: false, active: false },
];

const tx = (id: number, overrides: Partial<Transaction> = {}): Transaction => ({
  id,
  type: 'EXPENSE',
  category: { id: 4, name: 'Market', icon: 'bi-cart', color: '#F97316' },
  amount: 120.5,
  currency: 'TRY',
  transactionDate: '2026-12-01',
  description: `Kayıt ${id}`,
  paymentMethod: 'CARD',
  source: 'MANUAL',
  sourceRefId: null,
  editable: true,
  ...overrides,
});

const response = (content: Transaction[], page = 0, totalElements = content.length): TransactionListResponse => ({
  page: { content, page, size: 20, totalElements, totalPages: Math.max(1, Math.ceil(totalElements / 20)), first: page === 0, last: true },
  totals: { income: 0, expense: 1370.5, net: -1370.5, count: totalElements },
});

describe('TransactionsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const listRequests = () => http.match((r) => r.url === '/api/transactions' && r.method === 'GET');
  const lastList = (): TestRequest => {
    const requests = listRequests();
    expect(requests.length).toBeGreaterThan(0);
    return requests.at(-1)!;
  };
  const flushCategories = () =>
    http.match((r) => r.url === '/api/categories').forEach((r) => r.flush(categories.filter((c) => c.type === r.request.params.get('type'))));
  /**
   * Zoneless: rxResource isteği bir effect içinde başlatır; TestBed.tick() effect'leri çalıştırıp görünümü günceller.
   * whenStable() kullanılmaz: açık HTTP isteği olan resource "bekleyen iş" sayılır, flush edilmeden bitmez.
   * setTimeout(0): router.navigate (ListQuery) asenkron tamamlanır.
   */
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };

  const open = async (url: string, list = response([tx(1)])) => {
    await harness.navigateByUrl(url);
    await settle();
    flushCategories();
    lastList().flush(list);
    await settle();
  };

  beforeEach(async () => {
    registerLocaleData(localeTr);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            { path: 'expenses', data: { type: 'EXPENSE' }, component: TransactionsPage },
            { path: 'incomes', data: { type: 'INCOME' }, component: TransactionsPage },
          ],
          withComponentInputBinding(),
        ),
        { provide: LOCALE_ID, useValue: 'tr-TR' },
        { provide: TODAY, useValue: () => new Date(2026, 11, 10) },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('tipi route data dan alır; varsayılan sayfa/sıralama ile ister, pasif kategorileri de çeker', async () => {
    await harness.navigateByUrl('/expenses');
    await settle();

    const categoriesRequest = http.expectOne((r) => r.url === '/api/categories');
    expect(categoriesRequest.request.params.toString()).toBe('type=EXPENSE&includeInactive=true');
    categoriesRequest.flush(categories);
    const list = lastList();
    expect(list.request.params.toString()).toBe('page=0&size=20&sort=transactionDate,desc&type=EXPENSE');
    list.flush(response([tx(1)]));
  });

  it('satırları, filtrelenmiş toplamı ve kayıt sayısını gösterir', async () => {
    await open('/expenses', response([tx(1), tx(2)], 0, 2));

    expect(el().querySelectorAll('tbody tr').length).toBe(2);
    expect(el().querySelector('[data-testid=total]')!.textContent).toContain('1.370,50 ₺');
    expect(el().querySelector('[data-testid=count]')!.textContent).toContain('2 kayıt');
    expect(el().querySelector('h4')!.textContent).toContain('Giderler');
  });

  it('otomatik kayıtta kaynak rozeti gösterir, düzenle/sil gizlenir', async () => {
    await open('/expenses', response([tx(1, { source: 'GROUP', sourceRefId: 7, editable: false, category: { id: 11, name: 'Grup Harcaması', icon: 'bi-people', color: '#14B8A6' } })]));

    const row = el().querySelector('tbody tr')!;
    expect(row.textContent).toContain('Grup harcaması');
    expect(row.querySelector('[aria-label^="Sil"]')).toBeNull();
    expect(row.querySelector('[aria-label="Düzenlenemez"]')).not.toBeNull();
  });

  it('URL deki filtreleri isteğe ve forma uygular (sayfa yenilenince korunur)', async () => {
    await harness.navigateByUrl('/expenses?categoryIds=4&q=market&minAmount=100&paymentMethod=CARD&page=1&sort=amount,asc');
    await settle();
    flushCategories();

    const list = lastList();
    expect(list.request.params.toString()).toBe(
      'page=1&size=20&sort=amount,asc&categoryIds=4&minAmount=100&paymentMethod=CARD&q=market&type=EXPENSE',
    );
    list.flush(response([tx(1)]));
    await settle();

    expect(el().querySelector<HTMLSelectElement>('#f-category')!.selectedOptions[0].textContent).toContain('Market');
    expect(el().querySelector<HTMLInputElement>('app-search-input input')!.value).toBe('market');
    expect(el().querySelector('app-filter-panel .badge')!.textContent!.trim()).toBe('4');
  });

  it('filtre değişince URL güncellenir, sayfa 0 a döner ve yeni istek atılır', async () => {
    await open('/expenses?page=2');

    const select = el().querySelector<HTMLSelectElement>('#f-category')!;
    select.value = select.options[2].value; // Grup Harcaması
    select.dispatchEvent(new Event('change'));
    await settle();

    expect(router.url).toBe('/expenses?categoryIds=11');
    const list = lastList();
    expect(list.request.params.get('categoryIds')).toBe('11');
    expect(list.request.params.get('page')).toBe('0');
    list.flush(response([]));
  });

  it('yenilenirken eski satırlar kalır (tablo iskelete dönmez)', async () => {
    await open('/expenses', response([tx(1)]));

    await router.navigateByUrl('/expenses?q=x');
    await settle();

    expect(el().querySelector('.table-wrapper.is-loading tbody tr')).not.toBeNull();
    lastList().flush(response([]));
  });

  it('en düşük tutar en yüksekten büyükse istek atmaz, hata gösterir', async () => {
    await open('/expenses');
    const [min, max] = el().querySelectorAll<HTMLInputElement>('input[type=number]');

    min.value = '500';
    min.dispatchEvent(new Event('input'));
    min.dispatchEvent(new Event('blur'));
    await settle();
    lastList().flush(response([]));
    await settle();
    max.value = '100';
    max.dispatchEvent(new Event('input'));
    max.dispatchEvent(new Event('blur'));
    await settle();

    expect(router.url).toBe('/expenses?minAmount=500');
    expect(el().textContent).toContain('En düşük tutar en yüksek tutardan büyük olamaz');
    http.expectNone((r) => r.url === '/api/transactions');
  });

  it('gelir ekranında ödeme yöntemi ve kaynak filtresi yoktur', async () => {
    await harness.navigateByUrl('/incomes');
    await settle();
    flushCategories();
    const list = lastList();
    expect(list.request.params.get('type')).toBe('INCOME');
    list.flush(response([]));
    await settle();

    expect(el().querySelector('#f-payment')).toBeNull();
    expect(el().querySelector('#f-source')).toBeNull();
    expect(el().textContent).toContain('Henüz gelir yok');
  });

  it('silme onaylanınca DELETE atar ve listeyi yeniler', async () => {
    await open('/expenses', response([tx(1), tx(2)], 0, 2));
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);

    el().querySelector<HTMLButtonElement>('[aria-label="Sil: Kayıt 2"]')!.click();
    await settle();

    http.expectOne({ method: 'DELETE', url: '/api/transactions/2' }).flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    const reload = lastList();
    expect(reload.request.params.get('page')).toBe('0');
    reload.flush(response([tx(1)]));
  });

  it('sayfadaki son kayıt silinince önceki sayfaya geçer', async () => {
    await open('/expenses?page=1', response([tx(21)], 1, 21));
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);

    el().querySelector<HTMLButtonElement>('[aria-label="Sil: Kayıt 21"]')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/transactions/21' }).flush(null, { status: 204, statusText: 'No Content' });
    await settle();

    expect(router.url).toBe('/expenses');
    lastList().flush(response([tx(1)]));
  });

  it('son sayfanın ötesindeki sayfa (elle yazılmış link) son sayfaya yönlenir', async () => {
    await open('/expenses?page=5', response([], 5, 45)); // 45 kayıt / 20 = 3 sayfa (0..2)
    await settle();

    expect(router.url).toBe('/expenses?page=2');
    const list = lastList();
    expect(list.request.params.get('page')).toBe('2');
    list.flush(response([tx(41)], 2, 45));
  });

  it('silme vazgeçilirse istek atılmaz', async () => {
    await open('/expenses');
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(false);

    el().querySelector<HTMLButtonElement>('[aria-label="Sil: Kayıt 1"]')!.click();
    await settle();

    http.expectNone({ method: 'DELETE' });
  });
});
