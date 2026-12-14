import { HttpClient, HttpErrorResponse, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom } from 'rxjs';
import { environment } from '../../../environments/environment';
import { ToastService } from '../services/toast.service';
import { errorInterceptor } from './error.interceptor';
import { formRequest, silentRequest } from './http-context';

/**
 * Hangi hata için toast çıkar (PROJE_PLANI §9.4). Hata her durumda çağırana iletilmeli: form ekranları
 * validationErrors'u alanların altına basar. 401'leri (auth uçları hariç) authInterceptor yönetir.
 */
describe('errorInterceptor', () => {
  const api = environment.apiUrl;
  let http: HttpClient;
  let backend: HttpTestingController;
  let toastError: ReturnType<typeof vi.spyOn>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(withInterceptors([errorInterceptor])), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
    toastError = vi.spyOn(TestBed.inject(ToastService), 'error');
  });

  afterEach(() => backend.verify());

  /** İsteği atar, verilen hatayla yanıtlar ve çağırana ulaşan hatayı döner. */
  async function fail(url: string, status: number, body: object | null, options: object = {}): Promise<HttpErrorResponse> {
    const result = firstValueFrom(http.get(url, options)).then(
      () => {
        throw new Error('hata beklenirdi');
      },
      (e: HttpErrorResponse) => e,
    );
    backend.expectOne(url).flush(body, { status, statusText: 'x' });
    return result;
  }

  it('4xx\'te backend mesajını toast olarak gösterir ve hatayı çağırana iletir', async () => {
    const error = await fail(`${api}/budgets`, 409, { code: 'BUDGET_EXISTS', message: 'Bu ay için bütçe zaten var' });

    expect(toastError).toHaveBeenCalledExactlyOnceWith('Bu ay için bütçe zaten var', undefined);
    expect(error.status).toBe(409);
  });

  it('5xx\'te genel mesaj ve destek kodu gösterir', async () => {
    await fail(`${api}/reports`, 500, { code: 'INTERNAL_ERROR', message: 'iç ayrıntı', correlationId: '12345678-9' });

    expect(toastError).toHaveBeenCalledExactlyOnceWith(
      'Bir sorun oluştu, lütfen daha sonra tekrar deneyin',
      'Destek kodu: 12345678',
    );
  });

  it('API 401\'inde toast göstermez (authInterceptor yönetir)', async () => {
    await fail(`${api}/transactions`, 401, { code: 'AUTH_TOKEN_EXPIRED', message: 'Oturumun süresi doldu' });

    expect(toastError).not.toHaveBeenCalled();
  });

  it('auth uçlarındaki 401\'de toast gösterir (ör. şifre değişiminde yanlış şifre)', async () => {
    await fail(`${api}/auth/x`, 401, { code: 'AUTH_INVALID_CREDENTIALS', message: 'E-posta veya şifre hatalı' });

    expect(toastError).toHaveBeenCalledExactlyOnceWith('E-posta veya şifre hatalı', undefined);
  });

  it('form isteklerinde toast göstermez ama doğrulama hatalarını çağırana iletir', async () => {
    const body = { code: 'VALIDATION_FAILED', message: 'İstek doğrulanamadı',
      validationErrors: [{ field: 'amount', message: 'Tutar 0\'dan büyük olmalı' }] };

    const error = await fail(`${api}/transactions`, 400, body, { context: formRequest() });

    expect(toastError).not.toHaveBeenCalled();
    expect(error.error.validationErrors[0].field).toBe('amount');
  });

  it('sessiz isteklerde (ör. arka plan bildirim sorgusu) toast göstermez', async () => {
    await fail(`${api}/notifications/unread-count`, 503, null, { context: silentRequest() });

    expect(toastError).not.toHaveBeenCalled();
  });

  it('dış adresteki 401\'de de toast gösterir: authInterceptor yalnızca kendi API\'mizi yönetir', async () => {
    await fail('https://dis-servis.example.com/x', 401, null);

    expect(toastError).toHaveBeenCalledOnce();
  });
});
