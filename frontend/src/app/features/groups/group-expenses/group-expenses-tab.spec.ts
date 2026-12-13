import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting, TestRequest } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { AuthService } from '../../../core/auth/auth.service';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { PageResponse } from '../../../shared/models/page-response.model';
import { GroupDetailPage } from '../group-detail/group-detail-page';
import { Group, GroupExpense, GroupExpenseSummary, Member } from '../group.models';
import { GroupExpensesTab } from './group-expenses-tab';

registerLocaleData(localeTr);

const group: Group = {
  id: 5,
  name: 'Ev arkadaşları',
  description: 'Kira ve faturalar',
  status: 'ACTIVE',
  currency: 'TRY',
  ownerId: 1,
  myRole: 'OWNER',
  memberCount: 3,
  myBalance: -45.5,
  inviteCode: 'ABCD2345',
  createdAt: '2026-12-01T10:00:00Z',
};
const member = (userId: number, displayName: string): Member => ({
  userId,
  displayName,
  email: `${userId}@example.com`,
  role: userId === 1 ? 'OWNER' : 'MEMBER',
  joinedAt: '2026-12-01T10:00:00Z',
  balance: 0,
});
const members = [member(1, 'Ali'), member(2, 'Ayşe'), member(3, 'Can')];
const summary = (overrides: Partial<GroupExpenseSummary>): GroupExpenseSummary => ({
  id: 10,
  description: 'Market',
  amount: 300,
  currency: 'TRY',
  category: 'FOOD',
  expenseDate: '2026-12-10',
  splitType: 'EQUAL',
  paidByUserId: 2,
  paidByName: 'Ayşe',
  participantCount: 3,
  myShare: 100,
  editable: true,
  createdAt: '2026-12-10T10:00:00Z',
  ...overrides,
});
const page = (content: GroupExpenseSummary[], overrides: Partial<PageResponse<GroupExpenseSummary>> = {}) => ({
  content,
  page: 0,
  size: 20,
  totalElements: content.length,
  totalPages: content.length ? 1 : 0,
  ...overrides,
});
const rows = [
  summary({ id: 10 }),
  summary({ id: 11, description: 'Kira', amount: 9000, category: 'RENT', splitType: 'EXACT', myShare: null, editable: false, paidByUserId: 3, paidByName: 'Can' }),
];

describe('GroupDetailPage + GroupExpensesTab', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  const el = () => harness.routeNativeElement as HTMLElement;
  const text = (selector: string) => el().querySelector(selector)?.textContent!.replace(/\s+/g, ' ').trim();
  const button = (label: string) => [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.includes(label));
  const tableRows = () => [...el().querySelectorAll<HTMLTableRowElement>('tbody tr')];
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const expectList = (): TestRequest => http.expectOne((r) => r.method === 'GET' && r.url === '/api/groups/5/expenses');
  const flushShell = (g: Group = group) => {
    http.expectOne({ method: 'GET', url: '/api/groups/5' }).flush(g);
    http.expectOne({ method: 'GET', url: '/api/groups/5/members' }).flush(members);
  };
  const open = async (url = '/groups/5', g: Group = group, list = rows) => {
    await harness.navigateByUrl(url);
    await settle();
    flushShell(g);
    const req = expectList();
    req.flush(page(list));
    await settle();
    return req;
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
                { path: '', pathMatch: 'full', redirectTo: 'expenses' },
                { path: 'expenses', component: GroupExpensesTab },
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

  it('başlık: ad, sahip rozeti, üye sayısı, bakiyem; /groups/5 → expenses sekmesi', async () => {
    const req = await open();
    expect(TestBed.inject(Router).url).toBe('/groups/5/expenses');
    expect(req.request.params.get('sort')).toBe('expenseDate,desc');
    expect(text('h4')).toContain('Ev arkadaşları');
    expect(text('h4')).toContain('Sahip');
    expect(el().textContent).toContain('3 üye');
    expect(text('[data-testid=my-balance]')).toBe('Borçlusun 45,50 ₺');
    const active = el().querySelector('nav a.active')!;
    expect(active.textContent).toContain('Harcamalar');
    expect([...el().querySelectorAll('nav a')].map((a) => a.textContent!.trim())).toEqual(['Harcamalar', 'Bakiyeler', 'Ödemeler', 'Üyeler', 'İstatistik']);
  });

  it('liste: kategori, ödeyen, tutar, payım; düzenlenemeyen satırda düğme yok', async () => {
    await open();
    expect(text('[data-testid=count]')).toBe('2 harcama');
    const [market, rent] = tableRows();
    expect(market.textContent).toContain('Yemek');
    expect(market.textContent).toContain('Eşit · 3 kişi');
    expect(market.querySelector('[data-testid=my-share]')!.textContent!.trim()).toBe('100,00 ₺');
    expect(market.querySelector('button[aria-label="Düzenle: Market"]')).not.toBeNull();
    expect(rent.textContent).toContain('Kira');
    expect(rent.textContent).toContain('Can');
    expect(rent.querySelector('[data-testid=my-share]')!.textContent!.trim()).toBe('–');
    expect(rent.querySelector('button')).toBeNull();
  });

  it('filtreler URL\'e yazılır ve isteğe gider: ödeyen, kategori, yalnız katıldıklarım', async () => {
    await open();
    const payer = el().querySelector<HTMLSelectElement>('#f-payer')!;
    payer.selectedIndex = 2; // Ayşe
    payer.dispatchEvent(new Event('change'));
    await settle();
    let req = expectList();
    expect(req.request.params.get('paidBy')).toBe('2');
    req.flush(page([rows[0]]));
    await settle();

    el().querySelector<HTMLInputElement>('#f-mine')!.click();
    await settle();
    req = expectList();
    expect(req.request.params.get('participantId')).toBe('1');
    expect(TestBed.inject(Router).url).toContain('participantId=1');
    req.flush(page([]));
    await settle();
    expect(el().textContent).toContain('Filtreye uyan harcama yok');
  });

  it('URL\'deki filtre forma yansır', async () => {
    await open('/groups/5/expenses?category=RENT&participantId=1');
    expect(el().querySelector<HTMLSelectElement>('#f-category')!.selectedOptions[0].textContent!.trim()).toBe('Kira');
    expect(el().querySelector<HTMLInputElement>('#f-mine')!.checked).toBe(true);
  });

  it('ekle: pencere açılır, kaydedince liste ve başlık yenilenir', async () => {
    await open();
    button('Harcama ekle')!.click();
    await settle();
    expect(el().querySelector('app-group-expense-form-modal')).not.toBeNull();
    expect(el().querySelectorAll('li[aria-label^="Pay: "]').length).toBe(3);

    const description = el().querySelector<HTMLInputElement>('#expense-description')!;
    description.value = 'Su';
    description.dispatchEvent(new Event('input'));
    const amount = el().querySelector<HTMLInputElement>('#expense-amount')!;
    amount.value = '45';
    amount.dispatchEvent(new Event('input'));
    await settle();
    el().querySelector('app-group-expense-form-modal form')!.dispatchEvent(new Event('submit'));
    await settle();
    http.expectOne({ method: 'POST', url: '/api/groups/5/expenses' }).flush({ id: 12 });
    await settle();

    expect(el().querySelector('app-group-expense-form-modal')).toBeNull();
    flushShell({ ...group, myBalance: -30.5 });
    expectList().flush(page(rows));
    await settle();
    expect(text('[data-testid=my-balance]')).toBe('Borçlusun 30,50 ₺');
  });

  it('düzenle: detay (paylar) yüklenince pencere dolu açılır', async () => {
    await open();
    el().querySelector<HTMLButtonElement>('button[aria-label="Düzenle: Market"]')!.click();
    await settle();
    const detail: GroupExpense = {
      ...rows[0],
      createdBy: 2,
      createdByName: 'Ayşe',
      updatedAt: '2026-12-10T10:00:00Z',
      shares: members.map((m) => ({ userId: m.userId, displayName: m.displayName, amount: 100, percent: null })),
    };
    http.expectOne({ method: 'GET', url: '/api/groups/5/expenses/10' }).flush(detail);
    await settle();
    expect(el().querySelector('.modal-title')!.textContent).toContain('Harcamayı düzenle');
    expect(el().querySelector<HTMLInputElement>('#expense-description')!.value).toBe('Market');
  });

  it('sil: onaylanınca DELETE, liste ve başlık yenilenir; vazgeçince istek yok', async () => {
    await open();
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');

    el().querySelector<HTMLButtonElement>('button[aria-label="Sil: Market"]')!.click();
    await settle();
    http.expectNone({ method: 'DELETE' });

    el().querySelector<HTMLButtonElement>('button[aria-label="Sil: Market"]')!.click();
    await settle();
    expect(ask).toHaveBeenCalledTimes(2);
    http.expectOne({ method: 'DELETE', url: '/api/groups/5/expenses/10' }).flush(null);
    await settle();
    expect(success).toHaveBeenCalledWith('Harcama silindi');
    flushShell();
    expectList().flush(page([rows[1]]));
    await settle();
    expect(tableRows().length).toBe(1);
  });

  it('arşivli grup: uyarı var, ekle düğmesi yok (boş listede de)', async () => {
    await open('/groups/5', { ...group, status: 'ARCHIVED' }, []);
    expect(el().textContent).toContain('Bu grup arşivlenmiş');
    expect(el().textContent).toContain('Bu grupta kayıtlı harcama yok');
    expect(button('Harcama ekle')).toBeUndefined();
    expect(text('h4')).toContain('Arşivlendi');
  });

  it('üye olunmayan grup (403): bulunamadı kartı', async () => {
    await harness.navigateByUrl('/groups/5');
    await settle();
    http.expectOne('/api/groups/5').flush({ code: 'GROUP_NOT_MEMBER', message: 'x' }, { status: 403, statusText: 'Forbidden' });
    http.expectOne('/api/groups/5/members').flush({ code: 'GROUP_NOT_MEMBER', message: 'x' }, { status: 403, statusText: 'Forbidden' });
    await settle();
    expect(el().textContent).toContain('Grup bulunamadı');
    // Sekme kabuğun dışında kalır; liste isteği iptal edilmiş ya da hiç gitmemiş olabilir
    http.match((r) => r.url === '/api/groups/5/expenses');
  });
});
