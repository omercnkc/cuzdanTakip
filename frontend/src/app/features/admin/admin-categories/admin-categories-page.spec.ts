import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { AdminCategory } from '../admin.models';
import { AdminCategoriesPage } from './admin-categories-page';

const cat = (over: Partial<AdminCategory>): AdminCategory => ({
  id: 1, code: null, name: 'Market', type: 'EXPENSE', icon: 'bi-cart', color: '#16A34A', active: true, deletable: true, ...over,
});
const sample = [
  cat({}),
  cat({ id: 2, code: 'GROUP_EXPENSE', name: 'Grup Harcaması', icon: 'bi-people', deletable: false }),
  cat({ id: 3, name: 'Eski kategori', active: false }),
  cat({ id: 4, name: 'Maaş', type: 'INCOME', icon: 'bi-cash' }),
];

describe('AdminCategoriesPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  const el = () => harness.routeNativeElement as HTMLElement;
  const row = (id: number) => el().querySelector<HTMLElement>(`tr[data-id="${id}"]`);
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const open = async (url = '/admin/categories') => {
    await harness.navigateByUrl(url);
    await settle();
    http.expectOne({ method: 'GET', url: '/api/admin/categories' }).flush(sample);
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'admin/categories', component: AdminCategoriesPage }], withComponentInputBinding()),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('gider sekmesi: aktifler önce; kilitli kategori silinemez; pasif yeniden etkinleştirilebilir', async () => {
    await open();

    const ids = [...el().querySelectorAll('tbody tr')].map((r) => r.getAttribute('data-id'));
    expect(ids).toEqual(['2', '1', '3']); // "Grup Harcaması" < "Market" (tr), pasif en sonda
    expect(row(4)).toBeNull();
    expect(row(2)!.querySelector('.lock')).not.toBeNull();
    expect(row(2)!.querySelector('.delete-btn')).toBeNull();
    expect(row(2)!.textContent).toContain('GROUP_EXPENSE');
    expect(row(1)!.querySelector('.delete-btn')).not.toBeNull();
    expect(row(3)!.textContent).toContain('Pasif');
    expect(row(3)!.querySelector('.reactivate-btn')).not.toBeNull();
    expect(row(3)!.querySelector('.edit-btn')).toBeNull();
  });

  it('?type=INCOME gelir sekmesini açar', async () => {
    await open('/admin/categories?type=INCOME');
    expect(row(4)).not.toBeNull();
    expect(row(1)).toBeNull();
  });

  it('silme: kullanımdaysa pasifleşti bilgisi, liste yenilenir', async () => {
    const info = vi.spyOn(TestBed.inject(ToastService), 'info');
    await open();
    row(1)!.querySelector<HTMLButtonElement>('.delete-btn')!.click();
    await settle();

    http.expectOne({ method: 'DELETE', url: '/api/admin/categories/1' }).flush({ id: 1, result: 'DEACTIVATED' });
    await settle();
    expect(info).toHaveBeenCalledWith('Kategori pasifleştirildi', expect.any(String));
    http.expectOne({ method: 'GET', url: '/api/admin/categories' }).flush(sample);
  });

  it('yeniden etkinleştirme aynı adla admin ucuna POST eder', async () => {
    await open();
    row(3)!.querySelector<HTMLButtonElement>('.reactivate-btn')!.click();
    const req = http.expectOne({ method: 'POST', url: '/api/admin/categories' });
    expect(req.request.body).toEqual({ name: 'Eski kategori', type: 'EXPENSE', icon: 'bi-cart', color: '#16A34A' });
    req.flush(cat({ id: 3 }));
    await settle();
    http.expectOne({ method: 'GET', url: '/api/admin/categories' }).flush(sample);
  });

  it('düzenle: form sistem modunda açılır, kaydedince kapanır ve liste yenilenir', async () => {
    await open();
    row(1)!.querySelector<HTMLButtonElement>('.edit-btn')!.click();
    await settle();
    expect(el().querySelector('.modal-title')!.textContent).toContain('(sistem)');

    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne({ method: 'PUT', url: '/api/admin/categories/1' }).flush(cat({}));
    await settle();
    expect(el().querySelector('app-category-form-modal')).toBeNull();
    http.expectOne({ method: 'GET', url: '/api/admin/categories' }).flush(sample);
  });
});
