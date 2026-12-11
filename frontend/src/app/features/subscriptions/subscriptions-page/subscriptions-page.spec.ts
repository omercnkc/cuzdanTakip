import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { LOCALE_ID } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import localeTr from '@angular/common/locales/tr';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { TODAY } from '../../../shared/date/date-range';
import { Subscription, SubscriptionListResponse } from '../subscription.models';
import { SubscriptionsPage } from './subscriptions-page';

registerLocaleData(localeTr);

const category = { id: 9, name: 'Abonelik', icon: 'bi-arrow-repeat', color: '#6366F1' };
const sub = (overrides: Partial<Subscription>): Subscription => ({
  id: 1,
  name: 'Netflix',
  category,
  amount: 229.99,
  currency: 'TRY',
  billingCycle: 'MONTHLY',
  startDate: '2026-01-14',
  nextBillingDate: '2026-12-14',
  endDate: null,
  reminderDaysBefore: 3,
  autoCreateExpense: true,
  status: 'ACTIVE',
  monthlyCost: 229.99,
  ...overrides,
});

const response: SubscriptionListResponse = {
  items: [
    sub({ id: 1 }),
    sub({ id: 2, name: 'Spor Salonu', billingCycle: 'WEEKLY', amount: 100, monthlyCost: 433.33,
          nextBillingDate: '2026-12-25', category: { ...category, name: 'Sağlık' } }),
    sub({ id: 3, name: 'İngilizce kursu', billingCycle: 'YEARLY', amount: 1200, monthlyCost: 100,
          nextBillingDate: '2027-03-01', endDate: '2027-06-30', autoCreateExpense: false }),
    sub({ id: 4, name: 'Spotify', status: 'PAUSED' }),
    sub({ id: 5, name: 'Dergi', status: 'CANCELLED' }),
  ],
  activeCount: 3,
  monthlyTotal: 763.32,
  yearlyTotal: 9159.88,
};

describe('SubscriptionsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const text = (selector: string) => el().querySelector(selector)?.textContent?.replace(/\s+/g, ' ').trim();
  const names = () => [...el().querySelectorAll('[data-testid=name]')].map((n) => n.textContent!.trim());
  const card = (name: string) =>
    [...el().querySelectorAll<HTMLElement>('article')].find((a) => a.getAttribute('aria-label') === name)!;
  const button = (scope: HTMLElement, label: string) =>
    [...scope.querySelectorAll<HTMLButtonElement>('button')].find(
      (b) => b.textContent!.includes(label) || b.getAttribute('aria-label')?.startsWith(label),
    );
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const open = async (url = '/subscriptions', data = response) => {
    await harness.navigateByUrl(url);
    await settle();
    http.expectOne({ method: 'GET', url: '/api/subscriptions' }).flush(data);
    await settle();
  };
  const search = async (value: string) => {
    const input = el().querySelector<HTMLInputElement>('input[type=search]')!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'subscriptions', component: SubscriptionsPage }], withComponentInputBinding()),
        { provide: TODAY, useValue: () => new Date(2026, 11, 11) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('toplamları backend yanıtından gösterir, varsayılan sekme aktif', async () => {
    await open();

    expect(text('[data-testid=monthly-total]')).toBe('763,32 ₺');
    expect(text('[data-testid=yearly-total]')).toBe('9.159,88 ₺');
    expect(text('[data-testid=active-count]')).toBe('3');
    expect(names()).toEqual(['Netflix', 'Spor Salonu', 'İngilizce kursu']);
    const tabs = [...el().querySelectorAll('[role=tab]')].map((t) => t.textContent!.replace(/\s+/g, ' ').trim());
    expect(tabs).toEqual(['Aktif 3', 'Durdurulan 1', 'İptal edilen 1', 'Tümü 5']);
  });

  it('kart: tutar ve periyot, aylık karşılık, sonraki ödeme ve kalan gün', async () => {
    await open();

    const netflix = card('Netflix');
    expect(netflix.querySelector('[data-testid=amount]')!.textContent!.trim()).toBe('229,99 ₺');
    expect(netflix.textContent).toContain('/ ay');
    expect(netflix.querySelector('[data-testid=monthly-cost]')).toBeNull();
    expect(netflix.querySelector('[data-testid=next]')!.textContent!.replace(/\s+/g, ' ')).toContain('14 Ara 2026');
    expect(netflix.querySelector('[data-testid=next] .badge')!.textContent!.trim()).toBe('3 gün sonra');
    expect(netflix.querySelector('[data-testid=next] .badge')!.classList).toContain('text-bg-warning');

    const gym = card('Spor Salonu');
    expect(gym.textContent).toContain('/ hafta');
    expect(gym.querySelector('[data-testid=monthly-cost]')!.textContent!.trim()).toBe('≈ 433,33 ₺ / ay');
    expect(gym.querySelector('[data-testid=next] .badge')!.classList).not.toContain('text-bg-warning');

    const course = card('İngilizce kursu');
    expect(course.textContent).toContain('Bitiş: 30 Haz 2027');
    expect(course.textContent).toContain('Yalnızca hatırlatma');
  });

  it('sekme ?status ile gelir; değişim istek atmadan süzer; iptal edilende yalnızca sil var', async () => {
    await open('/subscriptions?status=CANCELLED');
    expect(names()).toEqual(['Dergi']);
    const dergi = card('Dergi');
    expect(button(dergi, 'Düzenle')).toBeUndefined();
    expect(button(dergi, 'İptal et')).toBeUndefined();
    expect(button(dergi, 'Sil')).toBeDefined();

    [...el().querySelectorAll<HTMLButtonElement>('[role=tab]')].find((t) => t.textContent!.includes('Tümü'))!.click();
    await settle();
    expect(router.url).toBe('/subscriptions?status=ALL');
    expect(names()).toHaveLength(5);

    [...el().querySelectorAll<HTMLButtonElement>('[role=tab]')].find((t) => t.textContent!.includes('Aktif'))!.click();
    await settle();
    expect(router.url).toBe('/subscriptions');
    http.expectNone('/api/subscriptions');
  });

  it('arama ad ve kategori adında, Türkçe harf duyarsız; toplamlar değişmez', async () => {
    await open();

    await search('İNGİLİZCE');
    expect(names()).toEqual(['İngilizce kursu']);
    await search('sağlık');
    expect(names()).toEqual(['Spor Salonu']);
    expect(text('[data-testid=monthly-total]')).toBe('763,32 ₺');

    await search('yok böyle');
    expect(el().textContent).toContain('Aramaya uyan abonelik yok');
  });

  it('hiç abonelik yoksa ekleme çağrısı gösterilir', async () => {
    await open('/subscriptions', { items: [], activeCount: 0, monthlyTotal: 0, yearlyTotal: 0 });
    expect(el().textContent).toContain('Henüz abonelik yok');
    expect(text('[data-testid=monthly-total]')).toBe('0,00 ₺');
  });

  it('durdur onaysız PATCH gönderir ve listeyi yeniler', async () => {
    await open();
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');

    button(card('Netflix'), 'Durdur')!.click();
    await settle();
    const request = http.expectOne({ method: 'PATCH', url: '/api/subscriptions/1/status' });
    expect(request.request.body).toEqual({ status: 'PAUSED' });
    request.flush(sub({ status: 'PAUSED' }));
    await settle();

    expect(success).toHaveBeenCalledWith('"Netflix" durduruldu');
    http.expectOne('/api/subscriptions').flush(response);
  });

  it('devam et ACTIVE gönderir', async () => {
    await open('/subscriptions?status=PAUSED');

    button(card('Spotify'), 'Devam et')!.click();
    await settle();
    expect(http.expectOne({ method: 'PATCH', url: '/api/subscriptions/4/status' }).request.body).toEqual({ status: 'ACTIVE' });
  });

  it('iptal onay ister; vazgeçilirse istek gitmez', async () => {
    await open();
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(false);

    button(card('Netflix'), 'İptal et')!.click();
    await settle();

    expect(ask).toHaveBeenCalledWith(expect.objectContaining({ title: 'Abonelik iptal edilsin mi?', danger: true }));
    http.expectNone({ method: 'PATCH' });

    ask.mockResolvedValue(true);
    button(card('Netflix'), 'İptal et')!.click();
    await settle();
    expect(http.expectOne({ method: 'PATCH', url: '/api/subscriptions/1/status' }).request.body).toEqual({ status: 'CANCELLED' });
  });

  it('sil onaydan sonra DELETE gönderir', async () => {
    await open();
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);

    button(card('Netflix'), 'Sil')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/subscriptions/1' }).flush(null);
    await settle();
    http.expectOne('/api/subscriptions').flush(response);
  });

  it('ekle modalı açılınca gider kategorileri yüklenir', async () => {
    await open();

    el().querySelector<HTMLButtonElement>('.btn-primary')!.click();
    await settle();

    expect(el().querySelector('app-subscription-form-modal')).not.toBeNull();
    http.expectOne('/api/categories?type=EXPENSE&includeInactive=true').flush([]);
  });
});
