import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { SKIP_ERROR_TOAST } from '../interceptors/http-context';
import { LoginResponse, User } from './auth.models';
import { AuthService } from './auth.service';

const user: User = {
  id: 7,
  email: 'ayse@ornek.com',
  firstName: 'Ayşe',
  lastName: 'Yılmaz',
  role: 'USER',
  status: 'ACTIVE',
  defaultCurrency: 'TRY',
  lastLoginAt: null,
  createdAt: '2026-01-01T00:00:00Z',
};
const session = (token: string, u: User = user): LoginResponse => ({ accessToken: token, expiresIn: 900, user: u });

describe('AuthService', () => {
  let service: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    service = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('başlangıçta oturum yoktur', () => {
    expect(service.isAuthenticated()).toBe(false);
    expect(service.currentUser()).toBeNull();
    expect(service.isAdmin()).toBe(false);
  });

  it('login token ve kullanıcıyı belleğe yazar, çerez için withCredentials gönderir', async () => {
    const result = firstValueFrom(service.login({ email: user.email, password: 'Sifre123' }));

    const req = http.expectOne('/api/auth/login');
    expect(req.request.method).toBe('POST');
    expect(req.request.withCredentials).toBe(true);
    req.flush(session('token-1'));

    expect(await result).toEqual(user);
    expect(service.accessToken()).toBe('token-1');
    expect(service.isAuthenticated()).toBe(true);
    expect(service.fullName()).toBe('Ayşe Yılmaz');
  });

  it('başarısız login oturum açmaz ve hatayı iletir', async () => {
    const result = firstValueFrom(service.login({ email: user.email, password: 'yanlis' }));
    http.expectOne('/api/auth/login').flush({ code: 'AUTH_INVALID_CREDENTIALS', message: 'x' }, { status: 401, statusText: 'Unauthorized' });

    await expect(result).rejects.toBeInstanceOf(HttpErrorResponse);
    expect(service.isAuthenticated()).toBe(false);
  });

  it('register oturum açmaz', async () => {
    const result = firstValueFrom(
      service.register({ firstName: 'Ayşe', lastName: 'Yılmaz', email: user.email, password: 'Sifre123' }),
    );
    http.expectOne('/api/auth/register').flush(user, { status: 201, statusText: 'Created' });

    expect(await result).toEqual(user);
    expect(service.isAuthenticated()).toBe(false);
  });

  it('admin rolü isAdmin ile okunur', () => {
    service.applySession(session('t', { ...user, role: 'ADMIN' }));
    expect(service.isAdmin()).toBe(true);
  });

  it('eşzamanlı refresh çağrıları tek HTTP isteğini paylaşır', async () => {
    const first = firstValueFrom(service.refresh());
    const second = firstValueFrom(service.refresh());

    const req = http.expectOne('/api/auth/refresh');
    expect(req.request.withCredentials).toBe(true);
    expect(req.request.context.get(SKIP_ERROR_TOAST)).toBe(true);
    req.flush(session('yeni'));

    expect(await first).toBe('yeni');
    expect(await second).toBe('yeni');
    expect(service.accessToken()).toBe('yeni');
  });

  it('refresh bittikten sonraki çağrı yeni istek atar', async () => {
    const first = firstValueFrom(service.refresh());
    http.expectOne('/api/auth/refresh').flush(session('a'));
    await first;

    const second = firstValueFrom(service.refresh());
    http.expectOne('/api/auth/refresh').flush(session('b'));
    expect(await second).toBe('b');
  });

  it('başarısız refresh oturumu temizler ve hatayı iletir', async () => {
    service.applySession(session('eski'));
    const result = firstValueFrom(service.refresh());
    http.expectOne('/api/auth/refresh').flush({}, { status: 401, statusText: 'Unauthorized' });

    await expect(result).rejects.toBeInstanceOf(HttpErrorResponse);
    expect(service.isAuthenticated()).toBe(false);
    expect(service.currentUser()).toBeNull();
  });

  it('restoreSession çerez geçerliyse oturumu geri getirir', async () => {
    const done = firstValueFrom(service.restoreSession());
    http.expectOne('/api/auth/refresh').flush(session('geri'));
    await done;

    expect(service.currentUser()).toEqual(user);
  });

  it('restoreSession çerez yoksa hata fırlatmadan anonim kalır', async () => {
    const done = firstValueFrom(service.restoreSession());
    http.expectOne('/api/auth/refresh').flush({}, { status: 401, statusText: 'Unauthorized' });

    await expect(done).resolves.toBeUndefined();
    expect(service.isAuthenticated()).toBe(false);
  });

  it('logout çağırır ve oturumu temizler; ardından oturum düşüşü bildirilmez', async () => {
    service.applySession(session('aktif'));
    const done = firstValueFrom(service.logout());

    const req = http.expectOne('/api/auth/logout');
    expect(req.request.withCredentials).toBe(true);
    req.flush(null, { status: 204, statusText: 'No Content' });
    await done;

    expect(service.isAuthenticated()).toBe(false);
    expect(service.markSessionExpired()).toBe(false);
  });

  it('markSessionExpired yalnızca açık oturum düştüğünde ve bir kez true döner', () => {
    expect(service.markSessionExpired()).toBe(false); // hiç oturum açılmadı
    service.applySession(session('t'));
    expect(service.markSessionExpired()).toBe(true);
    expect(service.markSessionExpired()).toBe(false);
  });

  it('logout sunucu hatasında da yerel oturumu temizler', async () => {
    service.applySession(session('aktif'));
    const done = firstValueFrom(service.logout());
    http.expectOne('/api/auth/logout').flush({}, { status: 500, statusText: 'Error' });
    await done;

    expect(service.isAuthenticated()).toBe(false);
  });

  it('oturum yokken logout istek atmaz', async () => {
    await firstValueFrom(service.logout());
    http.expectNone('/api/auth/logout');
  });
});
