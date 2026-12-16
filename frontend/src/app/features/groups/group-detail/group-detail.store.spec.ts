import { registerLocaleData } from '@angular/common';
import { HttpRequest, provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { RemoteChangesService } from '../../../core/services/remote-changes.service';
import { BalancesTab } from '../balances-tab/balances-tab';
import { GroupExpensesTab } from '../group-expenses/group-expenses-tab';
import { Group, MemberBalance, Transfer } from '../group.models';
import { MembersTab } from '../members-tab/members-tab';
import { SettlementsTab } from '../settlements-tab/settlements-tab';
import { GroupDetailPage } from './group-detail-page';

registerLocaleData(localeTr);

const group: Group = {
  id: 5,
  name: 'Ev arkadaşları',
  description: null,
  status: 'ACTIVE',
  currency: 'TRY',
  ownerId: 2,
  myRole: 'MEMBER',
  memberCount: 2,
  myBalance: -200,
  inviteCode: null,
  createdAt: '2026-12-01T10:00:00Z',
};
const balances: MemberBalance[] = [
  { userId: 2, displayName: 'Ayşe', balance: 200, active: true },
  { userId: 1, displayName: 'Ali', balance: -200, active: true },
];
const transfers: Transfer[] = [{ fromUserId: 1, fromName: 'Ali', toUserId: 2, toName: 'Ayşe', amount: 200 }];
const page = <T>(content: T[]) => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: content.length ? 1 : 0 });

/**
 * Uzaktan değişiklik akışı: RemoteChangesService.version artınca store reload() eder, version sekmelere yayılır.
 * Burada RemoteChangesService elle sürülen bir signal'dir (bildirim tarafı remote-changes.service.spec'te).
 */
describe('GroupDetailStore: uzaktan değişiklik ve sekme yenileme', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let remote: ReturnType<typeof signal<number>>;

  const el = () => harness.routeNativeElement as HTMLElement;
  const myBalance = () => el().querySelector('[data-testid=my-balance]')!.textContent!.replace(/\s+/g, ' ').trim();
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const isPending = (r: HttpRequest<unknown>) => r.url === '/api/groups/5/settlements' && r.params.get('size') === '100';
  const isHistory = (r: HttpRequest<unknown>) => r.url === '/api/groups/5/settlements' && r.params.get('size') !== '100';
  const isExpenses = (r: HttpRequest<unknown>) => r.method === 'GET' && r.url === '/api/groups/5/expenses';
  const flushShell = (g: Group = group) => {
    http.expectOne({ method: 'GET', url: '/api/groups/5' }).flush(g);
    http.expectOne({ method: 'GET', url: '/api/groups/5/members' }).flush([]);
  };
  /** expectOne: aynı istek iki kez gittiyse test burada düşer (çift istek yok kanıtı). */
  const flushBalancesTab = (b = balances, t = transfers) => {
    http.expectOne('/api/groups/5/balances').flush(b);
    http.expectOne('/api/groups/5/balances/simplified').flush(t);
    http.expectOne(isPending).flush(page([]));
  };

  beforeEach(async () => {
    remote = signal(7); // açılışta sıfırdan farklı: ilk değer tetiklememeli
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            {
              path: 'groups/:id',
              component: GroupDetailPage,
              children: [
                { path: 'expenses', component: GroupExpensesTab },
                { path: 'balances', component: BalancesTab },
                { path: 'settlements', component: SettlementsTab },
                { path: 'members', component: MembersTab },
              ],
            },
          ],
          withComponentInputBinding(),
        ),
        { provide: AuthService, useValue: { currentUser: signal({ id: 1 }) } },
        { provide: RemoteChangesService, useValue: { version: remote.asReadonly() } },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('doğrudan bakiyeler sekmesiyle açılış: her istek bir kez (sekmenin store.reload()\'u boşa düşer)', async () => {
    await harness.navigateByUrl('/groups/5/balances');
    await settle();
    flushShell();
    flushBalancesTab();
    await settle();
    http.expectNone(() => true);
    expect(myBalance()).toBe('Borçlusun 200,00 ₺');
  });

  it('uzaktan değişiklik: başlık, üyeler ve açık sekme bir kez yeniden istenir; eski değer yanıt gelene kadar görünür', async () => {
    await harness.navigateByUrl('/groups/5/balances');
    await settle();
    flushShell();
    flushBalancesTab();
    await settle();

    remote.set(8); // B, A'nın ödemesini onayladı → A'ya bildirim → okunmamış sayısı arttı
    await settle();
    // Yanıt gelmeden ekran iskelete dönmez (params değil reload(): değer korunur)
    expect(myBalance()).toBe('Borçlusun 200,00 ₺');
    expect(el().querySelector('[data-testid=transfers]')).not.toBeNull();

    flushShell({ ...group, myBalance: 0 });
    flushBalancesTab(balances.map((b) => ({ ...b, balance: 0 })), []);
    await settle();
    expect(myBalance()).toBe('Ödeşiksin');
    expect(el().querySelector('[data-testid=all-settled]')).not.toBeNull();
  });

  it('sekmeye geçmek başlığı tazeler, sekmenin kaynakları yine bir kez istenir', async () => {
    await harness.navigateByUrl('/groups/5/expenses');
    await settle();
    flushShell();
    http.expectOne(isExpenses).flush(page([]));
    await settle();

    await harness.navigateByUrl('/groups/5/balances');
    await settle();
    flushShell({ ...group, myBalance: -50 }); // bu arada bakiyem değişmiş
    flushBalancesTab();
    await settle();
    expect(myBalance()).toBe('Borçlusun 50,00 ₺');
  });

  it('hata veren liste uzaktan değişiklikte yeniden denenir', async () => {
    await harness.navigateByUrl('/groups/5/expenses');
    await settle();
    flushShell();
    http.expectOne(isExpenses).flush(null, { status: 500, statusText: 'Server Error' });
    await settle();
    expect(el().textContent).toContain('Tekrar dene');

    remote.update((v) => v + 1);
    await settle();
    flushShell();
    http.expectOne(isExpenses).flush(page([]));
    await settle();
    expect(el().textContent).not.toContain('Tekrar dene');
  });

  it('ödemeler sekmesi: uzaktan değişiklikte geçmiş ve bekleyenler bir kez, URL filtresi korunarak istenir', async () => {
    await harness.navigateByUrl('/groups/5/settlements?status=CONFIRMED');
    await settle();
    flushShell();
    http.expectOne(isHistory).flush(page([]));
    http.expectOne(isPending).flush(page([]));
    await settle();

    remote.update((v) => v + 1);
    await settle();
    flushShell();
    expect(http.expectOne(isHistory).request.params.get('status')).toBe('CONFIRMED');
    http.expectOne(isPending).flush(page([]));
    await settle();
  });

  it('üyeler sekmesi (sahip): davetler yalnızca uzaktan değişiklikte yenilenir', async () => {
    const owner = { ...group, ownerId: 1, myRole: 'OWNER' as const };
    await harness.navigateByUrl('/groups/5/members');
    await settle();
    flushShell(owner);
    await settle();
    http.expectOne('/api/groups/5/invitations').flush([]);
    await settle();

    remote.update((v) => v + 1); // davet edilen katıldı
    await settle();
    flushShell(owner);
    http.expectOne('/api/groups/5/invitations').flush([]);
    await settle();
  });
});
