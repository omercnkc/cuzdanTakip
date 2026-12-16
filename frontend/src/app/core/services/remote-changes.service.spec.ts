import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AppNotification } from '../../features/notifications/notification.models';
import { NotificationsService } from '../../features/notifications/notifications.service';
import { RemoteChangesService } from './remote-changes.service';

const COUNT_URL = '/api/notifications/unread-count';

const notification = (over: Partial<AppNotification> = {}): AppNotification => ({
  id: 1, type: 'GROUP_EXPENSE', title: 'Yeni grup harcaması', message: 'Ev grubuna 300 TL eklendi',
  refType: 'GROUP', refId: 5, isRead: false, readAt: null, createdAt: '2026-12-14T10:00:00Z', ...over,
});

describe('RemoteChangesService (okunmamış sayısı artışı)', () => {
  let http: HttpTestingController;
  let notifications: NotificationsService;
  let remote: RemoteChangesService;

  /** Zilin 30 sn'lik yoklamasındaki gibi sayıyı sorar ve sunucu yanıtını verir. */
  const poll = (count: number) => {
    notifications.refreshUnreadCount().subscribe();
    http.expectOne(COUNT_URL).flush({ count });
  };

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    notifications = TestBed.inject(NotificationsService);
    remote = TestBed.inject(RemoteChangesService);
  });

  afterEach(() => http.verify());

  it('ilk yanıt (açılıştaki 0 → N) taban değerdir, artış sayılmaz', () => {
    poll(3);
    expect(notifications.unreadCount()).toBe(3);
    expect(remote.version()).toBe(0);
  });

  it('sayı artınca bir kez artar; aynı kalınca ya da azalınca artmaz', () => {
    poll(1);
    poll(3);
    expect(remote.version()).toBe(1);
    poll(3);
    expect(remote.version()).toBe(1);
    poll(2); // başka sekmede okundu yapıldı
    expect(remote.version()).toBe(1);
    poll(4);
    expect(remote.version()).toBe(2);
  });

  it('okundu yap / sil sayıyı yerelde düşürür; sunucu aynı sayıyı dönünce artış sayılmaz', () => {
    poll(2);
    notifications.markRead(notification()).subscribe();
    http.expectOne('/api/notifications/1/read').flush(notification({ isRead: true }));
    notifications.delete(notification({ id: 2 })).subscribe();
    http.expectOne('/api/notifications/2').flush(null);
    expect(notifications.unreadCount()).toBe(0);
    poll(0);
    expect(remote.version()).toBe(0);
  });

  it('tümünü okundu yaptıktan sonra gelen yeni bildirim artış sayılır', () => {
    poll(5);
    notifications.markAllRead().subscribe();
    http.expectOne('/api/notifications/read-all').flush({ updated: 5 });
    expect(notifications.unreadCount()).toBe(0);
    poll(1);
    expect(remote.version()).toBe(1);
  });

  it('istek hata verirse taban değişmez', () => {
    poll(1);
    notifications.refreshUnreadCount().subscribe({ error: () => undefined });
    http.expectOne(COUNT_URL).flush(null, { status: 503, statusText: 'Unavailable' });
    expect(notifications.unreadCount()).toBe(1);
    poll(2);
    expect(remote.version()).toBe(1);
  });
});
