import { registerLocaleData } from '@angular/common';
import { HttpRequest, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { PageResponse } from '../../../shared/models/page-response.model';
import { Announcement } from '../admin.models';
import { AdminAnnouncementsPage } from './admin-announcements-page';

registerLocaleData(localeTr);

const announcement = (over: Partial<Announcement> = {}): Announcement => ({
  id: 1, title: 'Bakım', message: 'Gece 02:00\'de kısa bakım', createdBy: 1, createdByName: 'Sistem Yöneticisi',
  createdAt: '2026-12-10T10:00:00Z', ...over,
});
const pageOf = (content: Announcement[], page = 0): PageResponse<Announcement> => ({
  content, page, size: 10, totalElements: 25, totalPages: 3, first: page === 0, last: false,
});

describe('AdminAnnouncementsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let confirm: ReturnType<typeof vi.spyOn>;

  const el = () => harness.routeNativeElement as HTMLElement;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const isList = (r: HttpRequest<unknown>) => r.method === 'GET' && r.url === '/api/admin/announcements';
  const open = async (url = '/admin/announcements') => {
    await harness.navigateByUrl(url);
    await settle();
    const req = http.expectOne(isList);
    req.flush(pageOf([announcement(), announcement({ id: 2, title: 'Eski', createdByName: null })]));
    await settle();
    return req.request.params;
  };
  const type = (selector: string, value: string) => {
    const input = el().querySelector<HTMLInputElement | HTMLTextAreaElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  };
  const submit = async () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    await settle();
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'admin/announcements', component: AdminAnnouncementsPage }]),
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    confirm = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('geçmiş: sayfa boyutu 10, sort gönderilmez; silinmiş yazar adı yerine açıklama', async () => {
    const params = await open();
    expect(params.get('size')).toBe('10');
    expect(params.has('sort')).toBe(false);
    const items = el().querySelectorAll('li[data-id]');
    expect(items.length).toBe(2);
    expect(items[0].textContent).toContain('Sistem Yöneticisi');
    expect(items[1].textContent).toContain('Silinmiş yönetici');
  });

  it('boş ya da yalnızca boşluk: istek gitmez, alan hataları görünür; sayaçlar canlı', async () => {
    await open();
    type('#ann-title', '   ');
    await settle();
    expect(el().querySelector('[data-testid=title-count]')!.textContent).toBe('3/150');
    await submit();
    expect(confirm).not.toHaveBeenCalled();
    expect(el().querySelectorAll('.is-invalid').length).toBe(2);
  });

  it('yayınla: onaydan sonra kırpılmış POST; form sıfırlanır, ilk sayfadaysa geçmiş yenilenir', async () => {
    await open();
    type('#ann-title', '  Yeni özellik ');
    type('#ann-message', 'Raporlar sayfası yenilendi');
    await submit();

    expect((confirm.mock.calls[0][0] as { message: string }).message).toContain('tüm aktif kullanıcılara');
    const req = http.expectOne({ method: 'POST', url: '/api/admin/announcements' });
    expect(req.request.body).toEqual({ title: 'Yeni özellik', message: 'Raporlar sayfası yenilendi' });
    req.flush(announcement({ id: 3 }));
    await settle();

    expect(el().querySelector<HTMLInputElement>('#ann-title')!.value).toBe('');
    http.expectOne(isList).flush(pageOf([]));
  });

  it('başka sayfadayken yayınlanınca ilk sayfaya dönülür; vazgeçilirse istek yok', async () => {
    await open('/admin/announcements?page=2');
    type('#ann-title', 'Başlık');
    type('#ann-message', 'Mesaj');
    confirm.mockResolvedValueOnce(false);
    await submit();
    http.expectNone({ method: 'POST' });

    await submit();
    http.expectOne({ method: 'POST', url: '/api/admin/announcements' }).flush(announcement());
    await settle();
    expect(TestBed.inject(Router).url).toBe('/admin/announcements');
    expect(http.expectOne(isList).request.params.get('page')).toBe('0');
  });

  it('sunucu doğrulama hatası alanın altına yazılır', async () => {
    await open();
    type('#ann-title', 'Başlık');
    type('#ann-message', 'Mesaj');
    await submit();
    http.expectOne({ method: 'POST', url: '/api/admin/announcements' }).flush(
      { code: 'VALIDATION_FAILED', message: 'Doğrulama hatası', validationErrors: [{ field: 'message', message: 'Mesaj en fazla 500 karakter olabilir' }] },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();
    expect(el().textContent).toContain('Mesaj en fazla 500 karakter olabilir');
  });
});
