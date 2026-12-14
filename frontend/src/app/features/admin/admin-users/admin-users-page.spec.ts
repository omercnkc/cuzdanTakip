import { registerLocaleData } from '@angular/common';
import { HttpRequest, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { PageResponse } from '../../../shared/models/page-response.model';
import { AdminUser } from '../admin.models';
import { AdminUsersPage } from './admin-users-page';

registerLocaleData(localeTr);

const user = (over: Partial<AdminUser>): AdminUser => ({
  id: 2, email: 'ayse@ornek.com', firstName: 'Ayşe', lastName: 'Işık', role: 'USER', status: 'ACTIVE',
  defaultCurrency: 'TRY', lastLoginAt: '2026-12-10T08:00:00Z', createdAt: '2026-03-01T09:00:00Z', ...over,
});
const me = user({ id: 1, email: 'admin@ornek.com', firstName: 'Sistem', lastName: 'Yöneticisi', role: 'ADMIN' });
const pageOf = (content: AdminUser[]): PageResponse<AdminUser> => ({
  content, page: 0, size: 20, totalElements: content.length, totalPages: 1, first: true, last: true,
});
const sample = pageOf([
  me,
  user({}),
  user({ id: 3, email: 'mehmet@ornek.com', firstName: 'Mehmet', lastName: 'Kaya', status: 'BANNED' }),
  user({ id: 4, email: 'can@ornek.com', firstName: 'Can', lastName: 'Er', status: 'PASSIVE', lastLoginAt: null }),
]);

describe('AdminUsersPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;
  let confirm: ReturnType<typeof vi.spyOn>;

  const el = () => harness.routeNativeElement as HTMLElement;
  const row = (id: number) => el().querySelector<HTMLElement>(`tr[data-id="${id}"]`)!;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const isList = (r: HttpRequest<unknown>) => r.method === 'GET' && r.url === '/api/admin/users';
  const open = async (url = '/admin/users', data = sample) => {
    await harness.navigateByUrl(url);
    await settle();
    const req = http.expectOne(isList);
    req.flush(data);
    await settle();
    return req.request.params;
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'admin/users', component: AdminUsersPage }]),
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    TestBed.inject(AuthService).applySession({ accessToken: 't', expiresIn: 900, user: me });
    confirm = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('varsayılan: en yeni kayıt önce; rozetler, kendi satırında işlem yok, kapalı hesap engellenemez', async () => {
    const params = await open();

    expect(params.get('sort')).toBe('createdAt,desc');
    expect(params.get('page')).toBe('0');
    expect(params.has('search')).toBe(false);
    expect(el().querySelector('[data-testid=total]')!.textContent).toContain('4 kullanıcı');

    expect(row(1).textContent).toContain('Siz');
    expect(row(1).querySelector('.ban-btn, .role-btn')).toBeNull();
    expect(row(1).querySelector('.role-badge')!.textContent).toContain('Yönetici');

    expect(row(2).querySelector('.status-badge')!.textContent).toContain('Aktif');
    expect(row(2).querySelector('.ban-btn')!.textContent).toContain('Engelle');
    expect(row(2).querySelector('.role-btn')!.textContent).toContain('Yönetici yap');
    expect(row(3).querySelector('.ban-btn')!.textContent).toContain('Engeli kaldır');
    expect(row(4).querySelector('.status-badge')!.textContent).toContain('Hesabı kapalı');
    expect(row(4).querySelector('.ban-btn')).toBeNull();
    expect(row(4).textContent).toContain('Hiç');
  });

  it('URL filtreleri isteğe aynen gider ve forma yazılır; bozuk değerler yok sayılır', async () => {
    const params = await open(
      '/admin/users?search=ay%C5%9Fe&role=ADMIN&status=XYZ&registeredFrom=2026-01-01&registeredTo=2026-02-30&sort=email,asc',
    );

    expect(params.get('search')).toBe('ayşe');
    expect(params.get('role')).toBe('ADMIN');
    expect(params.has('status')).toBe(false);
    expect(params.get('registeredFrom')).toBe('2026-01-01');
    expect(params.has('registeredTo')).toBe(false);
    expect(params.get('sort')).toBe('email,asc');
    expect(el().querySelector<HTMLSelectElement>('#u-role')!.selectedOptions[0].textContent).toContain('Yönetici');
  });

  it('rol filtresi değişince URL güncellenir ve sayfa 0a döner', async () => {
    await open('/admin/users?page=2');
    const select = el().querySelector<HTMLSelectElement>('#u-status')!;
    select.value = select.options[2].value; // Engelli
    select.dispatchEvent(new Event('change'));
    await settle();

    expect(router.url).toBe('/admin/users?status=BANNED');
    http.expectOne(isList).flush(pageOf([]));
    await settle();
    expect(el().textContent).toContain('Filtreye uyan kullanıcı yok');
  });

  it('engelleme: onay penceresi sonuçlarını anlatır, PATCH status gider, liste yenilenir', async () => {
    const toast = vi.spyOn(TestBed.inject(ToastService), 'success');
    await open();
    row(2).querySelector<HTMLButtonElement>('.ban-btn')!.click();
    await settle();

    const options = confirm.mock.calls[0][0] as { message: string; danger: boolean };
    expect(options.message).toContain('Açık oturumları hemen kapanır');
    expect(options.danger).toBe(true);
    const req = http.expectOne({ method: 'PATCH', url: '/api/admin/users/2/status' });
    expect(req.request.body).toEqual({ status: 'BANNED' });
    req.flush(user({ status: 'BANNED' }));
    await settle();

    expect(toast).toHaveBeenCalledWith('Ayşe Işık engellendi');
    http.expectOne(isList).flush(sample);
  });

  it('engeli kaldırma ACTIVE gönderir; vazgeçilirse istek yok', async () => {
    await open();
    confirm.mockResolvedValueOnce(false);
    row(3).querySelector<HTMLButtonElement>('.ban-btn')!.click();
    await settle();
    http.expectNone({ method: 'PATCH' });

    row(3).querySelector<HTMLButtonElement>('.ban-btn')!.click();
    await settle();
    const req = http.expectOne({ method: 'PATCH', url: '/api/admin/users/3/status' });
    expect(req.request.body).toEqual({ status: 'ACTIVE' });
    req.flush(user({ id: 3 }));
    await settle();
    http.expectOne(isList).flush(sample);
  });

  it('rol: yönetici yapma PATCH role; son admin hatasında düğme yeniden açılır (mesajı interceptor gösterir)', async () => {
    await open();
    const btn = row(2).querySelector<HTMLButtonElement>('.role-btn')!;
    btn.click();
    await settle();
    expect((confirm.mock.calls[0][0] as { title: string }).title).toBe('Yönetici yapılsın mı?');

    const req = http.expectOne({ method: 'PATCH', url: '/api/admin/users/2/role' });
    expect(req.request.body).toEqual({ role: 'ADMIN' });
    expect(btn.disabled).toBe(true);
    req.flush({ code: 'LAST_ADMIN' }, { status: 422, statusText: 'Unprocessable' });
    await settle();
    expect(btn.disabled).toBe(false);
  });

  it('sıralama başlığı sort parametresini değiştirir', async () => {
    await open();
    [...el().querySelectorAll<HTMLElement>('th')].find((th) => th.textContent!.includes('E-posta'))!
      .querySelector<HTMLButtonElement>('button')!.click();
    await settle();
    expect(router.url).toBe('/admin/users?sort=email,desc');
    http.expectOne(isList).flush(sample);
  });
});
