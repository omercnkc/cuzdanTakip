import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { Category } from '../../transactions/transaction.models';
import { CategoriesPage } from './categories-page';

const categories: Category[] = [
  { id: 1, name: 'Maaş', type: 'INCOME', icon: 'bi-cash-stack', color: '#16A34A', system: true, active: true },
  { id: 4, name: 'Market', type: 'EXPENSE', icon: 'bi-cart', color: '#F97316', system: true, active: true },
  { id: 6, name: 'Kira', type: 'EXPENSE', icon: 'bi-house', color: '#8B5CF6', system: true, active: true },
  { id: 40, name: 'Kahve', type: 'EXPENSE', icon: 'bi-cup-hot', color: '#6B4F3A', system: false, active: true },
  { id: 41, name: 'İçecek', type: 'EXPENSE', icon: 'bi-cup-hot', color: '#0EA5E9', system: false, active: true },
  { id: 42, name: 'Hobi', type: 'EXPENSE', icon: 'bi-brush', color: '#EC4899', system: false, active: false },
  { id: 43, name: 'Kira geliri', type: 'INCOME', icon: 'bi-house', color: '#14B8A6', system: false, active: true },
];

describe('CategoriesPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  const el = () => harness.routeNativeElement as HTMLElement;
  const names = (testId: string) =>
    [...el().querySelectorAll(`[data-testid=${testId}] app-category-badge`)].map((b) => b.textContent!.trim());
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const open = async (url = '/categories', data = categories) => {
    await harness.navigateByUrl(url);
    await settle();
    const request = http.expectOne((r) => r.url === '/api/categories');
    expect(request.request.params.toString()).toBe('includeInactive=true');
    request.flush(data);
    await settle();
  };
  const search = async (text: string) => {
    const input = el().querySelector<HTMLInputElement>('input[type=search]')!;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'categories', component: CategoriesPage }], withComponentInputBinding()),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('gider sekmesinde sistem, kendi ve pasif kategorileri ayrı gösterir (tek istek)', async () => {
    await open();

    expect(names('system')).toEqual(['Market', 'Kira']);
    expect(names('mine')).toEqual(['Kahve', 'İçecek']);
    expect(names('inactive')).toEqual(['Hobi']);
    expect(el().querySelector('[data-testid=system] [aria-label^="Sil"]')).toBeNull();
  });

  it('sekme ?type ile gelir; sekme değişimi istek atmadan süzer', async () => {
    await open('/categories?type=INCOME');
    expect(names('system')).toEqual(['Maaş']);
    expect(names('mine')).toEqual(['Kira geliri']);

    [...el().querySelectorAll<HTMLButtonElement>('[role=tab]')].find((t) => t.textContent!.includes('Gider'))!.click();
    await settle();

    expect(router.url).toBe('/categories');
    expect(names('mine')).toEqual(['Kahve', 'İçecek']);
    http.expectNone('/api/categories');
  });

  it('geçersiz tip gider sekmesine düşer', async () => {
    await open('/categories?type=XYZ');
    expect(names('system')).toEqual(['Market', 'Kira']);
  });

  it('arama Türkçe büyük/küçük harf duyarsız (İ/i)', async () => {
    await open();
    await search('içe');

    expect(names('mine')).toEqual(['İçecek']);
    expect(el().textContent).toContain('Aramaya uyan sistem kategorisi yok');

    await search('Kİ');
    expect(names('system')).toEqual(['Kira']);
  });

  it('kendi kategorisi yoksa boş durum gösterilir', async () => {
    await open('/categories', categories.filter((c) => c.system));
    expect(el().textContent).toContain('Henüz kendi kategorin yok');
  });

  it('kullanılan kategori silinince pasifleştirildi bilgisi verilir ve liste yenilenir', async () => {
    await open();
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    const info = vi.spyOn(TestBed.inject(ToastService), 'info');

    el().querySelector<HTMLButtonElement>('[aria-label="Sil: Kahve"]')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/categories/40' }).flush({ id: 40, result: 'DEACTIVATED' });
    await settle();

    expect(info).toHaveBeenCalledWith('Kategori pasifleştirildi', 'Geçmiş kayıtlarda kullanıldığı için silinmedi.');
    http.expectOne('/api/categories?includeInactive=true').flush(categories);
  });

  it('kullanılmayan kategori silinir', async () => {
    await open();
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');

    el().querySelector<HTMLButtonElement>('[aria-label="Sil: İçecek"]')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/categories/41' }).flush({ id: 41, result: 'DELETED' });
    await settle();

    expect(success).toHaveBeenCalledWith('Kategori silindi');
    http.expectOne('/api/categories?includeInactive=true').flush(categories);
  });

  it('pasif kategori aynı ad/tip/ikon/renkle POST edilerek yeniden etkinleştirilir', async () => {
    await open();

    [...el().querySelectorAll<HTMLButtonElement>('[data-testid=inactive] button')][0].click();
    await settle();

    const request = http.expectOne({ method: 'POST', url: '/api/categories' });
    expect(request.request.body).toEqual({ name: 'Hobi', type: 'EXPENSE', icon: 'bi-brush', color: '#EC4899' });
    request.flush({ ...categories[5], active: true });
    await settle();
    http.expectOne('/api/categories?includeInactive=true').flush(categories);
  });

  it('ekle butonu açık sekmenin tipiyle modal açar', async () => {
    await open('/categories?type=INCOME');

    el().querySelector<HTMLButtonElement>('.btn-primary')!.click();
    await settle();

    expect(el().querySelector('app-category-form-modal')).not.toBeNull();
    expect(el().querySelector<HTMLInputElement>('#cat-type-income')!.checked).toBe(true);
  });
});
