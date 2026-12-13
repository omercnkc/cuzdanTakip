import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpRequest } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { GroupDetailPage } from '../group-detail/group-detail-page';
import { Group, Member, MemberBalance, Settlement, Transfer } from '../group.models';
import { SettlementsTab } from '../settlements-tab/settlements-tab';
import { BalancesTab } from './balances-tab';

registerLocaleData(localeTr);

const group: Group = {
  id: 5,
  name: 'Ev arkadaşları',
  description: null,
  status: 'ACTIVE',
  currency: 'TRY',
  ownerId: 2,
  myRole: 'MEMBER',
  memberCount: 3,
  myBalance: -200,
  inviteCode: null,
  createdAt: '2026-12-01T10:00:00Z',
};
const members: Member[] = [];
const balances: MemberBalance[] = [
  { userId: 2, displayName: 'Ayşe', balance: 150, active: true },
  { userId: 3, displayName: 'Can', balance: 50, active: true },
  { userId: 9, displayName: 'Deniz', balance: 0, active: false },
  { userId: 1, displayName: 'Ali', balance: -200, active: true },
];
const transfers: Transfer[] = [
  { fromUserId: 1, fromName: 'Ali', toUserId: 2, toName: 'Ayşe', amount: 150 },
  { fromUserId: 1, fromName: 'Ali', toUserId: 3, toName: 'Can', amount: 50 },
];
const settlement = (overrides: Partial<Settlement>): Settlement => ({
  id: 70,
  fromUserId: 1,
  fromName: 'Ali',
  toUserId: 2,
  toName: 'Ayşe',
  amount: 40,
  note: null,
  status: 'PENDING',
  createdAt: '2026-12-13T10:00:00Z',
  confirmedAt: null,
  canRespond: false,
  ...overrides,
});
const myOut = settlement({});
const toMe = settlement({ id: 71, fromUserId: 4, fromName: 'Bora', toUserId: 1, toName: 'Ali', amount: 25, note: 'nakit', canRespond: true });
const confirmed = settlement({ id: 60, status: 'CONFIRMED', amount: 100, confirmedAt: '2026-12-11T10:00:00Z', createdAt: '2026-12-10T10:00:00Z' });
const page = <T>(content: T[]) => ({ content, page: 0, size: 20, totalElements: content.length, totalPages: content.length ? 1 : 0 });

describe('Bakiyeler ve Ödemeler sekmeleri', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  const el = () => harness.routeNativeElement as HTMLElement;
  const norm = (s: string | null | undefined) => (s ?? '').replace(/\s+/g, ' ').trim();
  const button = (label: string) => [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => norm(b.textContent) === label);
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const isPending = (r: HttpRequest<unknown>) => r.url === '/api/groups/5/settlements' && r.params.get('size') === '100';
  const isHistory = (r: HttpRequest<unknown>) => r.url === '/api/groups/5/settlements' && r.params.get('size') !== '100';
  const flushShell = (g: Group = group) => {
    http.expectOne({ method: 'GET', url: '/api/groups/5' }).flush(g);
    http.expectOne({ method: 'GET', url: '/api/groups/5/members' }).flush(members);
  };
  const openBalances = async (opts: { g?: Group; t?: Transfer[]; b?: MemberBalance[]; p?: Settlement[] } = {}) => {
    await harness.navigateByUrl('/groups/5/balances');
    await settle();
    flushShell(opts.g);
    http.expectOne('/api/groups/5/balances').flush(opts.b ?? balances);
    http.expectOne('/api/groups/5/balances/simplified').flush(opts.t ?? transfers);
    http.expectOne(isPending).flush(page(opts.p ?? [myOut, toMe]));
    await settle();
  };
  const openSettlements = async (url = '/groups/5/settlements') => {
    await harness.navigateByUrl(url);
    await settle();
    flushShell();
    const history = http.expectOne(isHistory);
    history.flush(page([myOut, toMe, confirmed]));
    http.expectOne(isPending).flush(page([myOut, toMe]));
    await settle();
    return history;
  };

  beforeEach(async () => {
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
                { path: 'balances', component: BalancesTab },
                { path: 'settlements', component: SettlementsTab },
              ],
            },
          ],
          withComponentInputBinding(),
        ),
        { provide: AuthService, useValue: { currentUser: signal({ id: 1 }) } },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('bakiyeler: kim kime listesi, işaretli bakiyeler, ayrılan üye, onay bekleyen uyarıları', async () => {
    await openBalances();
    const rows = [...el().querySelectorAll('[data-testid=transfers] li')].map((li) => norm(li.textContent));
    // Angular şablondaki etiketler arası boşlukları atar: metin bitişik gelir
    expect(rows).toEqual(['SenAyşe150,00 ₺Öde', 'SenCan50,00 ₺Öde']);

    const balance = (name: string) => norm(el().querySelector(`li[aria-label="Bakiye: ${name}"]`)!.textContent);
    expect(balance('Ayşe')).toBe('Ayşe +150,00 ₺');
    expect(balance('Ali')).toBe('Ali (sen) −200,00 ₺');
    expect(balance('Deniz')).toContain('ayrıldı');
    expect(el().querySelector('li[aria-label="Bakiye: Ayşe"] .balance-bar')!.getAttribute('style')).toContain('width: 75%');

    expect(norm(el().querySelector('[data-testid=my-pending]')!.textContent)).toContain('Onay bekleyen ödemen: Ayşe · 40,00 ₺');
    expect(norm(el().querySelector('[data-testid=awaiting-me]')!.textContent)).toContain('1 ödeme onayını bekliyor');
    expect(el().querySelector('[data-testid=awaiting-me] a')!.getAttribute('href')).toBe('/groups/5/settlements?status=PENDING');
  });

  it('Öde: pencere alıcı ve en fazla tutarla açılır, bildirince onay bekleyenler yenilenir', async () => {
    await openBalances();
    el().querySelector<HTMLButtonElement>('button[aria-label="Öde: Ayşe"]')!.click();
    await settle();
    // 150 önerildi; ama Ayşe'ye 40 bekliyor → en fazla 110
    expect(el().querySelector<HTMLInputElement>('#settlement-amount')!.value).toBe('110,00');
    expect(el().querySelector<HTMLSelectElement>('#settlement-to')!.selectedOptions[0].textContent).toContain('Ayşe');

    el().querySelector('app-settlement-form-modal form')!.dispatchEvent(new Event('submit'));
    await settle();
    const req = http.expectOne({ method: 'POST', url: '/api/groups/5/settlements' });
    expect(req.request.body).toEqual({ toUserId: 2, amount: '110.00', note: null });
    req.flush(settlement({ id: 72, amount: 110 }));
    await settle();
    expect(el().querySelector('app-settlement-form-modal')).toBeNull();
    http.expectOne(isPending).flush(page([myOut, toMe, settlement({ id: 72, amount: 110 })]));
    await settle();
    expect(el().querySelectorAll('[data-testid=my-pending]').length).toBe(2);
  });

  it('herkes ödeşik: boş durum, Ödeme yap yok', async () => {
    const zero = balances.map((b) => ({ ...b, balance: 0 }));
    await openBalances({ t: [], b: zero, p: [] });
    expect(el().querySelector('[data-testid=all-settled]')).not.toBeNull();
    expect(button('Ödeme yap')).toBeUndefined();
  });

  it('arşivli grup: Öde ve Ödeme yap gizli', async () => {
    await openBalances({ g: { ...group, status: 'ARCHIVED' } });
    expect(el().querySelector('button[aria-label^="Öde:"]')).toBeNull();
    expect(button('Ödeme yap')).toBeUndefined();
  });

  it('ödemeler: onayımı bekleyenler kartı, geçmiş tablosu ve durum rozetleri', async () => {
    const history = await openSettlements();
    expect(history.request.params.get('sort')).toBe('createdAt,desc');
    expect(history.request.params.has('status')).toBe(false);
    const card = el().querySelector('[data-testid=awaiting-me]')!;
    expect(card.querySelectorAll('li').length).toBe(1);
    expect(norm(card.textContent)).toContain('Bora sana 25,00 ₺ ödediğini bildirdi');
    expect(norm(card.textContent)).toContain('“nakit”');

    const rows = [...el().querySelectorAll('tbody tr')].map((tr) => norm(tr.textContent));
    expect(rows[0]).toContain('Sen → Ayşe');
    expect(rows[0]).toContain('Onay bekliyor');
    expect(rows[1]).toContain('Bora → sana');
    expect(rows[2]).toContain('Onaylandı');
    expect(el().querySelector('[data-testid=count]')!.textContent!.trim()).toBe('3 ödeme');
  });

  it('durum filtresi URL\'e yazılır', async () => {
    await openSettlements();
    button('Onay bekliyor')!.click();
    await settle();
    expect(TestBed.inject(Router).url).toBe('/groups/5/settlements?status=PENDING');
    const req = http.expectOne(isHistory);
    expect(req.request.params.get('status')).toBe('PENDING');
    req.flush(page([]));
    await settle();
    expect(el().textContent).toContain('Bu durumda ödeme yok');
  });

  it('onayla: soru sorulur, POST confirm, liste + bakiyem yenilenir', async () => {
    await openSettlements();
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    button('Onayla')!.click();
    await settle();
    expect(ask.mock.calls[0][0].message).toContain('Bora sana 25,00 ₺ ödediğini bildirdi');
    http.expectOne({ method: 'POST', url: '/api/groups/5/settlements/71/confirm' }).flush(settlement({ ...toMe, status: 'CONFIRMED' }));
    await settle();
    expect(success).toHaveBeenCalledWith('Ödeme onaylandı');
    http.expectOne(isHistory).flush(page([]));
    http.expectOne(isPending).flush(page([myOut]));
    flushShell({ ...group, myBalance: -175 });
    await settle();
    expect(el().querySelector('[data-testid=awaiting-me]')).toBeNull();
  });

  it('reddet: tehlikeli onay, POST reject, bakiye yenilenmez; vazgeçince istek yok', async () => {
    await openSettlements();
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    button('Reddet')!.click();
    await settle();
    http.expectNone({ method: 'POST' });
    button('Reddet')!.click();
    await settle();
    expect(ask.mock.calls[1][0].danger).toBe(true);
    http.expectOne({ method: 'POST', url: '/api/groups/5/settlements/71/reject' }).flush(settlement({ ...toMe, status: 'REJECTED' }));
    await settle();
    http.expectOne(isHistory).flush(page([]));
    http.expectOne(isPending).flush(page([myOut]));
    http.expectNone('/api/groups/5');
  });
});
