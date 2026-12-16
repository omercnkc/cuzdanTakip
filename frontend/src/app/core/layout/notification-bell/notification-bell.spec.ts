import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { AppNotification } from '../../../features/notifications/notification.models';
import { NotificationBell, UNREAD_POLL_MS } from './notification-bell';

const COUNT_URL = '/api/notifications/unread-count';
const isList = (r: { url: string }) => r.url === '/api/notifications';

const notification = (over: Partial<AppNotification> = {}): AppNotification => ({
  id: 1, type: 'GROUP_EXPENSE', title: 'Yeni grup harcaması', message: 'Ev grubuna 300 TL eklendi',
  refType: 'GROUP', refId: 7, isRead: false, readAt: null, createdAt: new Date().toISOString(), ...over,
});

describe('NotificationBell', () => {
  let fixture: ComponentFixture<NotificationBell>;
  let http: HttpTestingController;
  let router: Router;
  let hidden: boolean;

  const el = () => fixture.nativeElement as HTMLElement;
  const badge = () => el().querySelector('.unread-badge')?.textContent?.trim() ?? null;
  const setHidden = (value: boolean) => {
    hidden = value;
    document.dispatchEvent(new Event('visibilitychange'));
  };
  const flushCount = (count: number) => {
    http.expectOne(COUNT_URL).flush({ count });
    fixture.detectChanges();
  };
  const openMenu = (items: AppNotification[], count = items.filter((n) => !n.isRead).length) => {
    el().querySelector<HTMLButtonElement>('.bell-btn')!.click();
    fixture.detectChanges();
    const list = http.expectOne(isList);
    expect(list.request.params.get('size')).toBe('5');
    list.flush({ content: items, page: 0, size: 5, totalElements: items.length, totalPages: 1, first: true, last: true });
    flushCount(count);
  };

  beforeEach(() => {
    vi.useFakeTimers();
    hidden = false;
    vi.spyOn(document, 'hidden', 'get').mockImplementation(() => hidden);
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture = TestBed.createComponent(NotificationBell);
    fixture.detectChanges();
  });

  afterEach(() => {
    fixture.destroy();
    http.verify();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('açılışta okunmamış sayısını sorar ve rozette gösterir; 0 ise rozet yok', () => {
    flushCount(3);
    expect(badge()).toBe('3');
    expect(el().querySelector('.bell-btn')!.getAttribute('aria-label')).toBe('Bildirimler, 3 okunmamış');

    vi.advanceTimersByTime(UNREAD_POLL_MS);
    flushCount(0);
    expect(badge()).toBeNull();
  });

  it('99 dan fazlası 99+ görünür', () => {
    flushCount(250);
    expect(badge()).toBe('99+');
  });

  it('30 sn de bir sorar; sekme arka plandayken durur, dönünce hemen sorar', () => {
    flushCount(1);
    vi.advanceTimersByTime(UNREAD_POLL_MS - 1);
    http.expectNone(COUNT_URL);
    vi.advanceTimersByTime(1);
    flushCount(2);

    setHidden(true);
    vi.advanceTimersByTime(UNREAD_POLL_MS * 4);
    http.expectNone(COUNT_URL);

    setHidden(false);
    flushCount(5);
    expect(badge()).toBe('5');
    vi.advanceTimersByTime(UNREAD_POLL_MS);
    flushCount(5);
  });

  it('istek hata verse de yoklama sürer', () => {
    http.expectOne(COUNT_URL).flush(null, { status: 503, statusText: 'Service Unavailable' });
    vi.advanceTimersByTime(UNREAD_POLL_MS);
    flushCount(4);
    expect(badge()).toBe('4');
  });

  it('menü son 5 bildirimi gösterir; okunmamışlar işaretli', () => {
    flushCount(1);
    openMenu([notification(), notification({ id: 2, title: 'Hoş geldiniz', type: 'SYSTEM', isRead: true, refType: null, refId: null })]);

    const items = el().querySelectorAll('.item');
    expect(items.length).toBe(2);
    expect(items[0].classList).toContain('unread');
    expect(items[0].textContent).toContain('Yeni grup harcaması');
    expect(items[0].textContent).toContain('az önce');
    expect(items[1].classList).not.toContain('unread');
  });

  it('bildirim yoksa boş durum gösterir', () => {
    flushCount(0);
    openMenu([]);
    expect(el().querySelector('.empty')!.textContent).toContain('Henüz bildiriminiz yok');
  });

  it('bildirime tıklayınca okundu yapılır, rozet azalır ve ilgili sayfaya gidilir', () => {
    flushCount(2);
    openMenu([notification()], 2);

    el().querySelector<HTMLButtonElement>('.item')!.click();
    const patch = http.expectOne('/api/notifications/1/read');
    expect(patch.request.method).toBe('PATCH');
    patch.flush(notification({ isRead: true }));
    fixture.detectChanges();

    expect(badge()).toBe('1');
    expect(router.navigateByUrl).toHaveBeenCalledWith('/groups/7');
    expect(el().querySelector('.bell-menu')).toBeNull();
  });

  it('okunmuş ve referanssız bildirim: istek atılmaz, yönlendirme yapılmaz', () => {
    flushCount(0);
    openMenu([notification({ isRead: true, refType: null, refId: null })]);
    el().querySelector<HTMLButtonElement>('.item')!.click();
    expect(router.navigateByUrl).not.toHaveBeenCalled();
  });

  it('tümünü okundu yap: rozet kalkar, öğeler okunmuş görünür', () => {
    flushCount(2);
    openMenu([notification(), notification({ id: 2 })]);

    el().querySelector<HTMLButtonElement>('.mark-all')!.click();
    const req = http.expectOne('/api/notifications/read-all');
    expect(req.request.method).toBe('PATCH');
    req.flush({ updated: 2 });
    fixture.detectChanges();

    expect(badge()).toBeNull();
    expect(el().querySelectorAll('.item.unread').length).toBe(0);
    expect(el().querySelector('.mark-all')).toBeNull();
  });

  it('liste yüklenemezse hata ve tekrar dene gösterir', () => {
    flushCount(0);
    el().querySelector<HTMLButtonElement>('.bell-btn')!.click();
    fixture.detectChanges();
    http.expectOne(isList).flush(null, { status: 500, statusText: 'Error' });
    flushCount(0);
    expect(el().textContent).toContain('Bildirimler yüklenemedi');
  });

  it('dışarı tıklayınca menü kapanır', () => {
    flushCount(0);
    openMenu([]);
    document.body.click();
    fixture.detectChanges();
    expect(el().querySelector('.bell-menu')).toBeNull();
  });

  it('okunmamış sayısı artınca zil çalar, animasyon bitince durur; açılıştaki ilk yanıt çaldırmaz', () => {
    const bell = () => el().querySelector('.bell-icon')!;
    flushCount(2);
    expect(bell().classList).not.toContain('ringing');

    vi.advanceTimersByTime(UNREAD_POLL_MS);
    flushCount(3);
    expect(bell().classList).toContain('ringing');

    bell().dispatchEvent(new Event('animationend'));
    fixture.detectChanges();
    expect(bell().classList).not.toContain('ringing');

    // Sayı aynı kalırsa (yeni bir şey yok) yeniden çalmaz
    vi.advanceTimersByTime(UNREAD_POLL_MS);
    flushCount(3);
    expect(bell().classList).not.toContain('ringing');
  });
});
