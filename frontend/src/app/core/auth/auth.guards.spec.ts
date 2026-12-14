import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes as appRoutes } from '../../app.routes';
import { MainLayout } from '../layout/main-layout/main-layout';
import { ADMIN_NAV_SECTIONS } from '../layout/nav-items';
import { ToastService } from '../services/toast.service';
import { adminGuard, authGuard, guestGuard } from './auth.guards';
import { LoginResponse, Role } from './auth.models';
import { AuthService } from './auth.service';

@Component({ template: '' })
class Stub {}

const session = (role: Role): LoginResponse => ({
  accessToken: 't',
  expiresIn: 900,
  user: {
    id: 1,
    email: 'a@b.com',
    firstName: 'A',
    lastName: 'B',
    role,
    status: 'ACTIVE',
    defaultCurrency: 'TRY',
    lastLoginAt: null,
    createdAt: '2026-01-01T00:00:00Z',
  },
});

describe('auth guards', () => {
  let auth: AuthService;
  let router: Router;
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', component: Stub, canActivate: [guestGuard] },
          { path: 'register', component: Stub, canActivate: [guestGuard] },
          {
            path: '',
            component: Stub,
            canActivate: [authGuard],
            canActivateChild: [authGuard],
            children: [],
          },
          { path: 'dashboard', component: Stub, canActivate: [authGuard] },
          { path: 'expenses', component: Stub, canActivate: [authGuard] },
          { path: 'admin', component: Stub, canActivate: [adminGuard] },
        ]),
      ],
    });
    auth = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  describe('authGuard', () => {
    it('giriş yapmamış kullanıcıyı dönüş adresiyle login e gönderir', async () => {
      await harness.navigateByUrl('/expenses?ay=2026-12');
      expect(router.url).toBe('/login?returnUrl=%2Fexpenses%3Fay%3D2026-12');
    });

    it('giriş yapmış kullanıcıyı geçirir', async () => {
      auth.applySession(session('USER'));
      await harness.navigateByUrl('/expenses');
      expect(router.url).toBe('/expenses');
    });

    it('çıkıştan sonra korumalı sayfaya tekrar girilemez', async () => {
      auth.applySession(session('USER'));
      await harness.navigateByUrl('/dashboard');
      auth.clearSession();
      await harness.navigateByUrl('/expenses');
      expect(router.url).toBe('/login?returnUrl=%2Fexpenses');
    });
  });

  describe('guestGuard', () => {
    it('giriş yapmamış kullanıcı login ve kayıt sayfalarını görür', async () => {
      await harness.navigateByUrl('/login');
      expect(router.url).toBe('/login');
      await harness.navigateByUrl('/register');
      expect(router.url).toBe('/register');
    });

    it('giriş yapmış kullanıcıyı dashboard a yönlendirir', async () => {
      auth.applySession(session('USER'));
      await harness.navigateByUrl('/login');
      expect(router.url).toBe('/dashboard');
    });
  });

  describe('adminGuard', () => {
    it('ADMIN girebilir', async () => {
      auth.applySession(session('ADMIN'));
      await harness.navigateByUrl('/admin');
      expect(router.url).toBe('/admin');
    });

    it('USER dashboard a döner ve uyarı görür', async () => {
      const warning = vi.spyOn(TestBed.inject(ToastService), 'warning');
      auth.applySession(session('USER'));
      await harness.navigateByUrl('/admin');
      expect(router.url).toBe('/dashboard');
      expect(warning).toHaveBeenCalledWith('Bu sayfaya erişim yetkiniz yok');
    });

    it('giriş yapmamış kullanıcı login e gider', async () => {
      await harness.navigateByUrl('/admin');
      expect(router.url).toBe('/login?returnUrl=%2Fadmin');
    });
  });
});

describe('app.routes guard bağlantıları', () => {
  const layout = appRoutes.find((r) => r.path === '' && r.children)!;

  it('ana layout authGuard ile korunur (giriş ve alt sayfa geçişleri)', () => {
    expect(layout.canActivate).toContain(authGuard);
    expect(layout.canActivateChild).toContain(authGuard);
  });

  it('/admin ayrı rota grubudur: aynı layout, yönetim menüsü, her geçişte adminGuard', () => {
    const admin = appRoutes.find((r) => r.path === 'admin')!;
    expect(admin.component).toBe(MainLayout);
    expect(admin.data).toEqual({ nav: 'admin' });
    expect(admin.canActivate).toContain(adminGuard);
    expect(admin.canActivateChild).toContain(adminGuard);
    // Menüdeki her öğenin rotası var; /admin özet sayfasına yönlenir
    const childPaths = admin.children!.map((r) => r.path);
    for (const item of ADMIN_NAV_SECTIONS.flatMap((s) => s.items)) {
      expect(childPaths).toContain(item.path.slice('/admin/'.length));
    }
    expect(admin.children!.find((r) => r.path === '')!.redirectTo).toBe('dashboard');
    // Kullanıcı layout'unun altında admin rotası kalmadı (adminGuard'sız ikinci bir yol olmasın)
    expect(layout.children!.some((r) => r.path?.startsWith('admin'))).toBe(false);
  });
});
