import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { Login } from '../login/login';
import { Register } from './register';

describe('Register', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'register', component: Register },
          { path: 'login', component: Login },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/register');
  });

  afterEach(() => http.verify());

  const el = () => harness.routeNativeElement as HTMLElement;
  const fill = (values: Record<string, string>) => {
    for (const [id, value] of Object.entries(values)) {
      const input = el().querySelector<HTMLInputElement>(`#${id}`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    harness.detectChanges();
  };
  const valid = {
    firstName: 'Ayşe', lastName: 'Yılmaz', email: 'ayse@ornek.com', password: 'Sifre123', passwordConfirm: 'Sifre123',
  };

  it('istemci tarafı kurallar: zayıf şifre ve eşleşmeyen tekrar gönderilmez', () => {
    fill({ ...valid, password: 'sadeceharf', passwordConfirm: 'baska' });
    submit();

    http.expectNone('/api/auth/register');
    expect(el().textContent).toContain('Şifre en az bir harf ve bir rakam içermelidir');
    expect(el().textContent).toContain('Şifreler eşleşmiyor');
  });

  it('sunucu doğrulama hataları ilgili alanların altına yazılır', () => {
    fill(valid);
    submit();
    http.expectOne('/api/auth/register').flush(
      {
        code: 'VALIDATION_FAILED',
        message: 'Doğrulama hatası',
        validationErrors: [{ field: 'lastName', message: 'Soyad en fazla 50 karakter olabilir' }],
      },
      { status: 400, statusText: 'Bad Request' },
    );
    harness.detectChanges();

    const lastName = el().querySelector('#lastName')!;
    expect(lastName.classList).toContain('is-invalid');
    expect(lastName.parentElement!.textContent).toContain('Soyad en fazla 50 karakter olabilir');
    expect(el().querySelector('.alert-danger')).toBeNull();
  });

  it('kayıtlı e-posta hatası e-posta alanında gösterilir', () => {
    fill(valid);
    submit();
    http.expectOne('/api/auth/register').flush(
      { code: 'USER_EMAIL_EXISTS', message: 'Bu e-posta adresiyle kayıtlı bir hesap zaten var' },
      { status: 409, statusText: 'Conflict' },
    );
    harness.detectChanges();

    expect(el().querySelector('#email')!.parentElement!.textContent).toContain('kayıtlı bir hesap zaten var');
  });

  it('başarılı kayıt oturum açmadan login e e-posta ile yönlendirir', async () => {
    fill(valid);
    submit();
    const req = http.expectOne('/api/auth/register');
    expect(req.request.body).toEqual({ firstName: 'Ayşe', lastName: 'Yılmaz', email: 'ayse@ornek.com', password: 'Sifre123' });
    req.flush({ ...valid, id: 1, role: 'USER', status: 'ACTIVE' }, { status: 201, statusText: 'Created' });
    await harness.fixture.whenStable();
    harness.detectChanges();

    expect(router.url).toBe('/login');
    expect(el().querySelector<HTMLInputElement>('#email')!.value).toBe('ayse@ornek.com');
    expect(TestBed.inject(AuthService).isAuthenticated()).toBe(false);
  });
});
