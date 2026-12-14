import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AuthService } from '../../core/auth/auth.service';
import { User } from '../../core/auth/auth.models';
import { ConfirmService } from '../../core/services/confirm.service';
import { ToastService } from '../../core/services/toast.service';
import { Profile } from './profile';

const user: User = {
  id: 1, email: 'ayse@ornek.com', firstName: 'Ayşe', lastName: 'Yılmaz', role: 'USER', status: 'ACTIVE',
  defaultCurrency: 'TRY', lastLoginAt: null, createdAt: '2026-01-01T00:00:00Z',
};

@Component({ template: '' })
class LoginStub {}

describe('Profile', () => {
  let fixture: ComponentFixture<Profile>;
  let http: HttpTestingController;
  let auth: AuthService;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'login', component: LoginStub }])],
    });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    auth.applySession({ accessToken: 'eski', expiresIn: 900, user });
    fixture = TestBed.createComponent(Profile);
    fixture.detectChanges();
  });

  afterEach(() => {
    // Gömülü bildirim tercihleri kartının isteği (kendi testleri notification-preferences.spec.ts'te)
    http.match('/api/notifications/preferences');
    http.verify();
  });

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

  it('bildirim tercihleri kartını içerir', () => {
    expect(el().querySelector('app-notification-preferences')).toBeTruthy();
  });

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
  describe('hesabı kapat', () => {
    const closeButton = () =>
      [...el().querySelectorAll<HTMLButtonElement>('[data-testid=close-account] button')].find((b) => b.textContent!.includes('Hesabımı kapat'))!;
    const tick = async () => {
      await new Promise((resolve) => setTimeout(resolve, 0));
      fixture.detectChanges();
    };
    const agreeAndClick = async () => {
      el().querySelector<HTMLInputElement>('#closeConfirm')!.click();
      fixture.detectChanges();
      closeButton().click();
      await tick();
    };

    it('onay kutusu işaretlenmeden düğme pasif', () => {
      expect(closeButton().disabled).toBe(true);
      el().querySelector<HTMLInputElement>('#closeConfirm')!.click();
      fixture.detectChanges();
      expect(closeButton().disabled).toBe(false);
    });

    it('onaylanınca DELETE (çerezle), oturum temizlenir, girişe yönlenir', async () => {
      const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
      const success = vi.spyOn(TestBed.inject(ToastService), 'success');
      await agreeAndClick();
      expect(ask.mock.calls[0][0].danger).toBe(true);

      const req = http.expectOne({ method: 'DELETE', url: '/api/users/me' });
      expect(req.request.withCredentials).toBe(true);
      req.flush(null, { status: 204, statusText: 'No Content' });
      await tick();
      expect(auth.currentUser()).toBeNull();
      expect(auth.markSessionExpired()).toBe(false); // "oturum sona erdi" toast'ı çıkmaz
      expect(success).toHaveBeenCalledWith('Hesabın kapatıldı', expect.any(String));
      expect(TestBed.inject(Router).url).toBe('/login');
    });

    it('vazgeçilirse istek gitmez', async () => {
      vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(false);
      await agreeAndClick();
      http.expectNone('/api/users/me');
    });

    it('gruplarda bakiye varsa (422) mesaj ve "Gruplarıma git"; oturum açık kalır', async () => {
      vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
      await agreeAndClick();
      http.expectOne('/api/users/me').flush(
        { code: 'GROUP_BALANCE_NOT_ZERO', message: 'Gruplardaki bakiyeniz sıfır değil; hesabı kapatmadan önce borç ve alacaklarınızı kapatın', status: 422 },
        { status: 422, statusText: 'Unprocessable Content' },
      );
      await tick();
      const alert = el().querySelector('[data-testid=close-account] .alert-danger')!;
      expect(alert.textContent).toContain('Gruplardaki bakiyeniz sıfır değil');
      expect(alert.querySelector('a')!.getAttribute('href')).toBe('/groups');
      expect(auth.currentUser()).not.toBeNull();
    });

    it('group-service kapalıysa (503) hesap kapatılmadı mesajı', async () => {
      vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
      await agreeAndClick();
      http.expectOne('/api/users/me').flush(
        { code: 'SERVICE_UNAVAILABLE', message: 'Bağımlı servis şu anda yanıt vermiyor', status: 503 },
        { status: 503, statusText: 'Service Unavailable' },
      );
      await tick();
      const alert = el().querySelector('[data-testid=close-account] .alert-danger')!;
      expect(alert.textContent).toContain('hesabın kapatılmadı');
      expect(alert.querySelector('a')).toBeNull();
    });
  });
});
