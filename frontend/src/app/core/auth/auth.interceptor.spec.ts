import { HttpClient, HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { errorInterceptor } from '../interceptors/error.interceptor';
import { ToastService } from '../services/toast.service';
import { LoginResponse } from './auth.models';
import { authInterceptor } from './auth.interceptor';
import { AuthService } from './auth.service';

const session = (token: string): LoginResponse => ({
  accessToken: token,
  expiresIn: 900,
  user: {
    id: 1,
    email: 'a@b.com',
    firstName: 'A',
    lastName: 'B',
    role: 'USER',
    status: 'ACTIVE',
    defaultCurrency: 'TRY',
    lastLoginAt: null,
    createdAt: '2026-01-01T00:00:00Z',
  },
});
const unauthorized = { status: 401, statusText: 'Unauthorized' };
const expiredBody = { code: 'AUTH_TOKEN_EXPIRED', message: 'Oturum süresi doldu' };

describe('authInterceptor', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let auth: AuthService;
  let toast: ToastService;
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([errorInterceptor, authInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    toast = TestBed.inject(ToastService);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
  });

  afterEach(() => backend.verify());

  const bearer = (req: TestRequest) => req.request.headers.get('Authorization');

  it('API isteklerine Bearer başlığı ekler', () => {
    auth.applySession(session('t1'));
    http.get('/api/budget/x').subscribe();

    expect(bearer(backend.expectOne('/api/budget/x'))).toBe('Bearer t1');
  });

  it('herkese açık auth uçlarına ve dış adreslere token eklemez', () => {
    auth.applySession(session('t1'));
    http.post('/api/auth/login', {}).subscribe();
    http.post('/api/auth/refresh', null).subscribe();
    http.get('https://disari.example.com/api/x').subscribe();

    expect(bearer(backend.expectOne('/api/auth/login'))).toBeNull();
    expect(bearer(backend.expectOne('/api/auth/refresh'))).toBeNull();
    expect(bearer(backend.expectOne('https://disari.example.com/api/x'))).toBeNull();
  });

  it('logout isteğine token ekler', () => {
    auth.applySession(session('t1'));
    auth.logout().subscribe();

    expect(bearer(backend.expectOne('/api/auth/logout'))).toBe('Bearer t1');
  });

  it('401 gelince refresh yapar, isteği yeni token ile tekrarlar; toast göstermez', async () => {
    auth.applySession(session('eski'));
    const errorToast = vi.spyOn(toast, 'error');
    const result = firstValueFrom(http.get<{ ok: boolean }>('/api/budget/x'));

    backend.expectOne('/api/budget/x').flush(expiredBody, unauthorized);
    backend.expectOne('/api/auth/refresh').flush(session('yeni'));
    const retry = backend.expectOne('/api/budget/x');
    expect(bearer(retry)).toBe('Bearer yeni');
    retry.flush({ ok: true });

    expect(await result).toEqual({ ok: true });
    expect(errorToast).not.toHaveBeenCalled();
  });

  it('eşzamanlı 401lerde tek refresh atılır, tüm istekler yeni token ile tekrarlanır', async () => {
    auth.applySession(session('eski'));
    const a = firstValueFrom(http.get('/api/budget/a'));
    const b = firstValueFrom(http.get('/api/budget/b'));
    const c = firstValueFrom(http.get('/api/group/c'));

    backend.expectOne('/api/budget/a').flush(expiredBody, unauthorized);
    backend.expectOne('/api/budget/b').flush(expiredBody, unauthorized);
    backend.expectOne('/api/group/c').flush(expiredBody, unauthorized);
    backend.expectOne('/api/auth/refresh').flush(session('yeni')); // expectOne: tek istek

    for (const url of ['/api/budget/a', '/api/budget/b', '/api/group/c']) {
      const retry = backend.expectOne(url);
      expect(bearer(retry)).toBe('Bearer yeni');
      retry.flush({ url });
    }
    expect(await Promise.all([a, b, c])).toEqual([
      { url: '/api/budget/a' },
      { url: '/api/budget/b' },
      { url: '/api/group/c' },
    ]);
  });

  it('token başka istekle zaten yenilendiyse refresh atmadan yeni token ile tekrarlar', async () => {
    auth.applySession(session('eski'));
    const result = firstValueFrom(http.get('/api/budget/x'));
    const first = backend.expectOne('/api/budget/x');

    auth.applySession(session('yeni')); // bu arada başka bir istek refresh yapmış
    first.flush(expiredBody, unauthorized);

    const retry = backend.expectOne('/api/budget/x');
    expect(bearer(retry)).toBe('Bearer yeni');
    retry.flush({});
    await result;
    backend.expectNone('/api/auth/refresh');
  });

  it('refresh başarısızsa oturumu kapatır, tek uyarı gösterir ve bir kez login e yönlendirir', async () => {
    auth.applySession(session('eski'));
    const warning = vi.spyOn(toast, 'warning');
    const errorToast = vi.spyOn(toast, 'error');
    const a = firstValueFrom(http.get('/api/budget/a'));
    const b = firstValueFrom(http.get('/api/budget/b'));

    backend.expectOne('/api/budget/a').flush(expiredBody, unauthorized);
    backend.expectOne('/api/budget/b').flush(expiredBody, unauthorized);
    backend.expectOne('/api/auth/refresh').flush({ code: 'AUTH_REFRESH_TOKEN_INVALID', message: 'x' }, unauthorized);

    await expect(a).rejects.toBeInstanceOf(HttpErrorResponse);
    await expect(b).rejects.toBeInstanceOf(HttpErrorResponse);
    expect(auth.isAuthenticated()).toBe(false);
    expect(warning).toHaveBeenCalledTimes(1);
    expect(errorToast).not.toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledTimes(1);
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { returnUrl: '/' } });
  });

  it('tekrar gönderilen istek yine 401 alırsa döngüye girmez', async () => {
    auth.applySession(session('eski'));
    const result = firstValueFrom(http.get('/api/budget/x'));

    backend.expectOne('/api/budget/x').flush(expiredBody, unauthorized);
    backend.expectOne('/api/auth/refresh').flush(session('yeni'));
    backend.expectOne('/api/budget/x').flush(expiredBody, unauthorized);

    await expect(result).rejects.toBeInstanceOf(HttpErrorResponse);
    backend.expectNone('/api/auth/refresh');
  });

  it('login 401 refresh tetiklemez ve hata mesajı toast olarak gösterilir', async () => {
    const errorToast = vi.spyOn(toast, 'error');
    const result = firstValueFrom(auth.login({ email: 'a@b.com', password: 'yanlis' }));

    backend
      .expectOne('/api/auth/login')
      .flush({ code: 'AUTH_INVALID_CREDENTIALS', message: 'E-posta veya şifre hatalı' }, unauthorized);

    await expect(result).rejects.toBeInstanceOf(HttpErrorResponse);
    backend.expectNone('/api/auth/refresh');
    expect(errorToast).toHaveBeenCalledWith('E-posta veya şifre hatalı');
  });

  it('401 dışındaki hatalara dokunmaz', async () => {
    auth.applySession(session('t'));
    const result = firstValueFrom(http.get('/api/budget/x'));
    backend.expectOne('/api/budget/x').flush({ code: 'FORBIDDEN', message: 'Yetkiniz yok' }, { status: 403, statusText: 'Forbidden' });

    await expect(result).rejects.toMatchObject({ status: 403 });
    backend.expectNone('/api/auth/refresh');
  });
});
