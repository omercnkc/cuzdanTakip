import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { Login } from './login';

@Component({ template: '' })
class Stub {}

const user = {
  id: 1, email: 'ayse@ornek.com', firstName: 'Ayşe', lastName: 'Y', role: 'USER', status: 'ACTIVE',
  defaultCurrency: 'TRY', lastLoginAt: null, createdAt: '2026-01-01T00:00:00Z',
};

describe('Login', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'login', component: Login },
          { path: 'dashboard', component: Stub },
          { path: 'expenses', component: Stub },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  const el = () => harness.routeNativeElement as HTMLElement;
  const fill = (id: string, value: string) => {
    const input = el().querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    harness.detectChanges();
  };

  it('boş form gönderilmez, alan hataları gösterilir', async () => {
    await harness.navigateByUrl('/login');
    submit();

    http.expectNone('/api/auth/login');
    expect(el().textContent).toContain('Bu alan boş olamaz');
  });

  it('başarılı girişte güvenli returnUrl e gider', async () => {
    await harness.navigateByUrl('/login?returnUrl=%2Fexpenses');
    fill('email', ' ayse@ornek.com ');
    fill('password', 'Sifre123');
    submit();

    const req = http.expectOne('/api/auth/login');
    expect(req.request.body).toEqual({ email: 'ayse@ornek.com', password: 'Sifre123' });
    req.flush({ accessToken: 't', expiresIn: 900, user });
    await harness.fixture.whenStable();

    expect(router.url).toBe('/expenses');
    expect(TestBed.inject(AuthService).isAuthenticated()).toBe(true);
  });

  it('dış adrese işaret eden returnUrl yok sayılır', async () => {
    await harness.navigateByUrl('/login?returnUrl=%2F%2Fevil.com');
    fill('email', 'ayse@ornek.com');
    fill('password', 'Sifre123');
    submit();
    http.expectOne('/api/auth/login').flush({ accessToken: 't', expiresIn: 900, user });
    await harness.fixture.whenStable();

    expect(router.url).toBe('/dashboard');
  });

  it('kilitli hesap mesajı form üstünde gösterilir, şifre temizlenir', async () => {
    await harness.navigateByUrl('/login');
    fill('email', 'ayse@ornek.com');
    fill('password', 'yanlis1');
    submit();
    http.expectOne('/api/auth/login').flush(
      { code: 'AUTH_ACCOUNT_LOCKED', message: 'Çok fazla hatalı deneme yapıldı. 15 dakika sonra tekrar deneyin' },
      { status: 423, statusText: 'Locked' },
    );
    harness.detectChanges();

    expect(el().querySelector('.alert-danger')?.textContent).toContain('15 dakika sonra tekrar deneyin');
    expect(el().querySelector<HTMLInputElement>('#password')!.value).toBe('');
  });

  it('kayıttan gelinince e-posta dolu ve bilgi mesajı görünür', async () => {
    await router.navigate(['/login'], { state: { email: 'yeni@ornek.com', registered: true } });
    harness.detectChanges();

    expect(el().querySelector<HTMLInputElement>('#email')!.value).toBe('yeni@ornek.com');
    expect(el().querySelector('.alert-success')).toBeTruthy();
  });

  it('hatalı girişte giriş düğmesi bir kez sallanır, animasyon bitince sınıf kalkar', async () => {
    await harness.navigateByUrl('/login');
    const button = () => el().querySelector<HTMLButtonElement>('button[type=submit]')!;
    fill('email', 'ayse@ornek.com');
    fill('password', 'yanlis1');
    submit();
    http.expectOne('/api/auth/login').flush(
      { code: 'AUTH_INVALID_CREDENTIALS', message: 'E-posta veya şifre hatalı' },
      { status: 401, statusText: 'Unauthorized' },
    );
    harness.detectChanges();
    expect(button().classList).toContain('shake');

    button().dispatchEvent(new Event('animationend'));
    harness.detectChanges();
    expect(button().classList).not.toContain('shake');
  });
});
