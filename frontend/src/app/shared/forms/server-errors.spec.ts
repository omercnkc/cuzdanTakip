import { HttpErrorResponse } from '@angular/common/http';
import { FormControl, FormGroup } from '@angular/forms';
import { applyServerErrors } from './server-errors';

const httpError = (status: number, body: unknown) => new HttpErrorResponse({ status, error: body });
const apiBody = (code: string, message: string, validationErrors?: { field: string; message: string }[]) => ({
  timestamp: '',
  status: 400,
  error: '',
  code,
  message,
  path: '/api/x',
  validationErrors,
});

describe('applyServerErrors', () => {
  let form: FormGroup<{ email: FormControl<string>; password: FormControl<string> }>;

  beforeEach(() => {
    form = new FormGroup({
      email: new FormControl('', { nonNullable: true }),
      password: new FormControl('', { nonNullable: true }),
    });
  });

  it('validationErrors alanlara yazılır, form üstü mesaj kalmaz', () => {
    const error = httpError(
      400,
      apiBody('VALIDATION_FAILED', 'Doğrulama hatası', [{ field: 'email', message: 'Geçerli bir e-posta adresi giriniz' }]),
    );

    expect(applyServerErrors(form, error)).toBeNull();
    expect(form.controls.email.errors).toEqual({ server: 'Geçerli bir e-posta adresi giriniz' });
    expect(form.controls.email.touched).toBe(true);
  });

  it('forma karşılığı olmayan alan hatası form üstünde gösterilir', () => {
    const error = httpError(400, apiBody('VALIDATION_FAILED', 'x', [{ field: 'defaultCurrency', message: 'Geçersiz para birimi' }]));
    expect(applyServerErrors(form, error)).toBe('Geçersiz para birimi');
  });

  it('hata kodu belirtilen alana yönlendirilebilir', () => {
    const error = httpError(409, apiBody('USER_EMAIL_EXISTS', 'Bu e-posta adresiyle kayıtlı bir hesap zaten var'));
    expect(applyServerErrors(form, error, { USER_EMAIL_EXISTS: 'email' })).toBeNull();
    expect(form.controls.email.errors?.['server']).toBe('Bu e-posta adresiyle kayıtlı bir hesap zaten var');
  });

  it('alan hatası olmayan 4xx için backend mesajı döner', () => {
    expect(applyServerErrors(form, httpError(401, apiBody('AUTH_INVALID_CREDENTIALS', 'E-posta veya şifre hatalı')))).toBe(
      'E-posta veya şifre hatalı',
    );
  });

  it('ağ hatası ve 5xx için genel metin döner', () => {
    expect(applyServerErrors(form, httpError(0, null))).toBe('Sunucuya ulaşılamıyor');
    expect(applyServerErrors(form, httpError(500, null))).toBe('Bir sorun oluştu, lütfen daha sonra tekrar deneyin');
  });

  it('kullanıcı alanı düzenleyince sunucu hatası temizlenir', () => {
    applyServerErrors(form, httpError(409, apiBody('USER_EMAIL_EXISTS', 'var')), { USER_EMAIL_EXISTS: 'email' });
    form.controls.email.setValue('yeni@ornek.com');
    expect(form.controls.email.errors).toBeNull();
  });
});
