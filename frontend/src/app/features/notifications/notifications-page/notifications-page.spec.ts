import { registerLocaleData } from '@angular/common';
import { HttpRequest, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ToastService } from '../../../core/services/toast.service';
import { PageResponse } from '../../../shared/models/page-response.model';
import { AppNotification } from '../notification.models';
import { NotificationsService } from '../notifications.service';
import { NotificationsPage } from './notifications-page';

registerLocaleData(localeTr);

const notification = (over: Partial<AppNotification> = {}): AppNotification => ({
  id: 1, type: 'GROUP_EXPENSE', title: 'Yeni grup harcaması', message: 'Ev grubuna 300 TL eklendi',
  refType: 'GROUP', refId: 7, isRead: false, readAt: null, createdAt: new Date().toISOString(), ...over,
});
const pageOf = (content: AppNotification[], totalElements = content.length): PageResponse<AppNotification> => ({
  content, page: 0, size: 20, totalElements, totalPages: Math.max(1, Math.ceil(totalElements / 20)), first: true, last: true,
});

const sample = pageOf([
  notification(),
  notification({ id: 2, type: 'BILL', title: 'Fatura yaklaşıyor', message: 'Elektrik faturasının son günü yarın',
    refType: 'BILL', refId: 4 }),
  notification({ id: 3, type: 'SYSTEM', title: 'Hoş geldiniz', message: 'Cüzdan Takip e hoş geldiniz',
    refType: null, refId: null, isRead: true }),
]);

describe('NotificationsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let router: Router;
  let toast: ToastService;

  const el = () => harness.routeNativeElement as HTMLElement;
  const items = () => [...el().querySelectorAll<HTMLElement>('.item')];
  const item = (id: number) => el().querySelector<HTMLElement>(`.item[data-id="${id}"]`)!;
  const statusTab = (label: string) =>
    [...el().querySelectorAll<HTMLButtonElement>('.status-tab')].find((b) => b.textContent!.includes(label))!;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const isList = (r: HttpRequest<unknown>) => r.method === 'GET' && r.url === '/api/notifications';
  const flushList = (data: PageResponse<AppNotification>) => {
    const req = http.expectOne(isList);
    req.flush(data);
    return req.request.params;
  };
  const flushCount = (count: number) => http.expectOne('/api/notifications/unread-count').flush({ count });
  const open = async (url = '/notifications', data = sample, unread = 2) => {
    await harness.navigateByUrl(url);
    await settle();
    flushCount(unread);
    const params = flushList(data);
    await settle();
    return params;
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'notifications', component: NotificationsPage }]),
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    toast = TestBed.inject(ToastService);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('filtresiz açılır: isRead/type/sort gönderilmez, okunmamışlar işaretli', async () => {
    const params = await open();

    expect(params.has('isRead')).toBe(false);
    expect(params.has('type')).toBe(false);
    expect(params.has('sort')).toBe(false);
    expect(params.has('status')).toBe(false);
    expect(params.get('page')).toBe('0');
    expect(items().length).toBe(3);
    expect(item(1).classList).toContain('unread');
    expect(item(3).classList).not.toContain('unread');
    expect(item(2).textContent).toContain('Fatura');
    expect(statusTab('Tümü').getAttribute('aria-pressed')).toBe('true');
    expect(el().querySelector('[data-testid=unread-count]')!.textContent!.trim()).toBe('2');
  });

  it('URL deki status=unread → isRead=false, type → type olarak istenir', async () => {
    const params = await open('/notifications?status=unread&type=BILL');
    expect(params.get('isRead')).toBe('false');
    expect(params.get('type')).toBe('BILL');
    expect(statusTab('Okunmamış').getAttribute('aria-pressed')).toBe('true');
    expect(el().querySelector<HTMLSelectElement>('.type-filter')!.value).toBe('BILL');
  });

  it('bozuk filtre değerleri yok sayılır', async () => {
    const params = await open('/notifications?status=xyz&type=YOK');
    expect(params.has('isRead')).toBe(false);
    expect(params.has('type')).toBe(false);
  });

  it('okunmuş sekmesi ve tür seçimi URL ye yazılır, sayfa 0 a döner', async () => {
    await open('/notifications?page=2', pageOf(sample.content, 60));
    statusTab('Okunmuş').click();
    await settle();
    expect(router.url).toBe('/notifications?status=read');
    expect(flushList(sample).get('isRead')).toBe('true');
    await settle();

    const select = el().querySelector<HTMLSelectElement>('.type-filter')!;
    select.value = 'SYSTEM';
    select.dispatchEvent(new Event('change'));
    await settle();
    expect(router.url).toBe('/notifications?status=read&type=SYSTEM');
    expect(flushList(sample).get('type')).toBe('SYSTEM');
  });

  it('bildirime tıklayınca okundu yapılır, rozet azalır, ilgili sayfaya gidilir', async () => {
    await open();
    const notifications = TestBed.inject(NotificationsService);
    const navigate = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);

    item(2).click();
    http.expectOne('/api/notifications/2/read').flush(notification({ id: 2, isRead: true }));

    expect(navigate).toHaveBeenCalledWith('/bills');
    expect(notifications.unreadCount()).toBe(1);
  });

  it('referanssız okunmuş bildirime tıklayınca istek ve yönlendirme olmaz', async () => {
    await open();
    const navigate = vi.spyOn(router, 'navigateByUrl');
    item(3).click();
    expect(navigate).not.toHaveBeenCalled();
  });

  it('okundu yap düğmesi: satıra tıklama sayılmaz, liste yenilenir', async () => {
    await open();
    const navigate = vi.spyOn(router, 'navigateByUrl');

    item(1).querySelector<HTMLButtonElement>('.mark-read')!.click();
    const req = http.expectOne('/api/notifications/1/read');
    expect(req.request.method).toBe('PATCH');
    req.flush(notification({ isRead: true }));
    await settle();
    flushList(pageOf([notification({ isRead: true }), ...sample.content.slice(1)]));
    await settle();

    expect(navigate).not.toHaveBeenCalled();
    expect(item(1).querySelector('.mark-read')).toBeNull();
  });

  it('sil: DELETE gönderilir, toast ve liste yenilenir', async () => {
    await open();
    const success = vi.spyOn(toast, 'success');

    item(3).querySelector<HTMLButtonElement>('.delete')!.click();
    const req = http.expectOne('/api/notifications/3');
    expect(req.request.method).toBe('DELETE');
    req.flush(null, { status: 204, statusText: 'No Content' });
    await settle();
    flushList(pageOf(sample.content.slice(0, 2)));

    expect(success).toHaveBeenCalledWith('Bildirim silindi');
  });

  it('tümünü okundu yap: rozet sıfırlanır, düğme pasifleşir', async () => {
    await open();
    const success = vi.spyOn(toast, 'success');
    const button = el().querySelector<HTMLButtonElement>('.mark-all')!;
    expect(button.disabled).toBe(false);

    button.click();
    http.expectOne('/api/notifications/read-all').flush({ updated: 2 });
    await settle();
    flushList(pageOf(sample.content.map((n) => ({ ...n, isRead: true }))));
    await settle();

    expect(success).toHaveBeenCalledWith('2 bildirim okundu yapıldı');
    expect(button.disabled).toBe(true);
    expect(el().querySelector('[data-testid=unread-count]')).toBeNull();
  });

  it('boş liste: filtreye göre boş durum metni', async () => {
    await open('/notifications?status=unread', pageOf([]), 0);
    expect(el().textContent).toContain('Okunmamış bildiriminiz yok');
  });

  it('yükleme hatası: uyarı ve tekrar dene', async () => {
    await harness.navigateByUrl('/notifications');
    await settle();
    flushCount(0);
    http.expectOne(isList).flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(el().textContent).toContain('Bildirimler yüklenemedi');

    [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.includes('Tekrar dene'))!.click();
    await settle();
    flushList(sample);
    await settle();
    expect(items().length).toBe(3);
  });
});
