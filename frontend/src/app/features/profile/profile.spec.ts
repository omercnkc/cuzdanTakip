import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AuthService } from '../../core/auth/auth.service';
import { User } from '../../core/auth/auth.models';
import { ToastService } from '../../core/services/toast.service';
import { Profile } from './profile';

const user: User = {
  id: 1, email: 'ayse@ornek.com', firstName: 'Ayşe', lastName: 'Yılmaz', role: 'USER', status: 'ACTIVE',
  defaultCurrency: 'TRY', lastLoginAt: null, createdAt: '2026-01-01T00:00:00Z',
};

describe('Profile', () => {
  let fixture: ComponentFixture<Profile>;
  let http: HttpTestingController;
  let auth: AuthService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    auth.applySession({ accessToken: 'eski', expiresIn: 900, user });
    fixture = TestBed.createComponent(Profile);
    fixture.detectChanges();
  });

  afterEach(() => http.verify());

  const el = () => fixture.nativeElement as HTMLElement;
  const fill = (id: string, value: string) => {
    const input = el().querySelector<HTMLInputElement>(`#${id}`)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  };
  const submit = (index: number) => {
    el().querySelectorAll('form')[index].dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };

  it('mevcut bilgileri gösterir', () => {
    expect(el().querySelector<HTMLInputElement>('#firstName')!.value).toBe('Ayşe');
    expect(el().textContent).toContain('ayse@ornek.com');
    expect(el().textContent).toContain('Kullanıcı');
  });

  it('profil güncellenince oturumdaki kullanıcı da güncellenir', () => {
    fill('firstName', ' Ayşegül ');
    fixture.detectChanges();
    submit(0);

    const req = http.expectOne('/api/users/me');
    expect(req.request.method).toBe('PUT');
    expect(req.request.body).toEqual({ firstName: 'Ayşegül', lastName: 'Yılmaz' });
    req.flush({ ...user, firstName: 'Ayşegül' });

    expect(auth.fullName()).toBe('Ayşegül Yılmaz');
  });

  it('şifre değişince yeni token uygulanır ve form temizlenir', () => {
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    fill('currentPassword', 'Eski1234');
    fill('newPassword', 'Yeni1234');
    fill('newPasswordConfirm', 'Yeni1234');
    submit(1);

    const req = http.expectOne('/api/users/me/password');
    expect(req.request.body).toEqual({ currentPassword: 'Eski1234', newPassword: 'Yeni1234' });
    expect(req.request.withCredentials).toBe(true);
    req.flush({ accessToken: 'yeni', expiresIn: 900, user });
    fixture.detectChanges();

    expect(auth.accessToken()).toBe('yeni');
    expect(el().querySelector<HTMLInputElement>('#currentPassword')!.value).toBe('');
    expect(success).toHaveBeenCalled();
  });

  it('mevcut şifre yanlışsa hata mevcut şifre alanında gösterilir', () => {
    fill('currentPassword', 'Yanlis123');
    fill('newPassword', 'Yeni1234');
    fill('newPasswordConfirm', 'Yeni1234');
    submit(1);
    http.expectOne('/api/users/me/password').flush(
      { code: 'CURRENT_PASSWORD_INVALID', message: 'Mevcut şifre hatalı' },
      { status: 400, statusText: 'Bad Request' },
    );
    fixture.detectChanges();

    expect(el().querySelector('#currentPassword')!.parentElement!.textContent).toContain('Mevcut şifre hatalı');
    expect(auth.accessToken()).toBe('eski');
  });

  it('yeni şifre tekrarı eşleşmezse istek atılmaz', () => {
    fill('currentPassword', 'Eski1234');
    fill('newPassword', 'Yeni1234');
    fill('newPasswordConfirm', 'Yeni9999');
    submit(1);

    http.expectNone('/api/users/me/password');
    expect(el().textContent).toContain('Şifreler eşleşmiyor');
  });
});
