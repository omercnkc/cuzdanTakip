import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService } from '../../auth/auth.service';
import { Topbar } from './topbar';

describe('Topbar', () => {
  let fixture: ComponentFixture<Topbar>;
  let http: HttpTestingController;
  let auth: AuthService;
  let router: Router;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
    auth.applySession({
      accessToken: 't',
      expiresIn: 900,
      user: {
        id: 1, email: 'ayse@ornek.com', firstName: 'ayşe', lastName: 'ışık', role: 'USER', status: 'ACTIVE',
        defaultCurrency: 'TRY', lastLoginAt: null, createdAt: '2026-01-01T00:00:00Z',
      },
    });
    fixture = TestBed.createComponent(Topbar);
    fixture.detectChanges();
  });

  const el = () => fixture.nativeElement as HTMLElement;
  const openMenu = () => {
    el().querySelector<HTMLButtonElement>('[aria-haspopup="menu"]')!.click();
    fixture.detectChanges();
  };

  it('kullanıcı adını ve Türkçe baş harfleri gösterir', () => {
    expect(el().querySelector('.avatar')!.textContent!.trim()).toBe('AI');
    expect(el().textContent).toContain('ayşe ışık');
  });

  it('menü açılır, dışarı tıklayınca kapanır', () => {
    openMenu();
    expect(el().querySelector('.dropdown-menu')).toBeTruthy();
    document.body.click();
    fixture.detectChanges();
    expect(el().querySelector('.dropdown-menu')).toBeNull();
  });

  it('bildirim zili gösterilir; zile tıklanınca kullanıcı menüsü kapanır', () => {
    http.expectOne('/api/notifications/unread-count').flush({ count: 2 });
    fixture.detectChanges();
    expect(el().querySelector('app-notification-bell .unread-badge')!.textContent!.trim()).toBe('2');

    openMenu();
    el().querySelector<HTMLButtonElement>('.bell-btn')!.click();
    fixture.detectChanges();
    expect(el().querySelector('.dropdown-menu[role="menu"]')).toBeNull();
    expect(el().querySelector('.bell-menu')).toBeTruthy();
  });

  it('çıkış yap: logout çağrılır, oturum temizlenir, login e gidilir', () => {
    openMenu();
    [...el().querySelectorAll<HTMLButtonElement>('button.dropdown-item')].find((b) => b.textContent!.includes('Çıkış'))!.click();

    http.expectOne('/api/auth/logout').flush(null, { status: 204, statusText: 'No Content' });
    expect(auth.isAuthenticated()).toBe(false);
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { replaceUrl: true });
  });
});
