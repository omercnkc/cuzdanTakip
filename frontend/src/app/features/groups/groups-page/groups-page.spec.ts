import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { Group, Invitation } from '../group.models';
import { GroupsPage } from './groups-page';

registerLocaleData(localeTr);

const group = (overrides: Partial<Group>): Group => ({
  id: 1,
  name: 'Ev',
  description: null,
  status: 'ACTIVE',
  currency: 'TRY',
  ownerId: 7,
  myRole: 'MEMBER',
  memberCount: 3,
  myBalance: 0,
  inviteCode: null,
  createdAt: '2026-12-01T10:00:00Z',
  ...overrides,
});
const groups: Group[] = [
  group({ id: 1, name: 'Ev arkadaşları', description: 'Kira ve faturalar', myRole: 'OWNER', myBalance: 150.5, inviteCode: 'ABCD2345' }),
  group({ id: 2, name: 'Bodrum tatili', memberCount: 5, myBalance: -320 }),
  group({ id: 3, name: 'Ofis yemeği', memberCount: 2, myBalance: 0 }),
  group({ id: 4, name: 'Eski ev', status: 'ARCHIVED', myRole: 'OWNER' }),
];
const invitation: Invitation = {
  id: 40,
  groupId: 8,
  groupName: 'Kayak',
  inviterName: 'Ali Kaya',
  inviteeEmail: 'ayse@example.com',
  registered: true,
  status: 'PENDING',
  expiresAt: '2026-12-20T09:00:00Z',
  createdAt: '2026-12-13T09:00:00Z',
};

describe('GroupsPage', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  const el = () => harness.routeNativeElement as HTMLElement;
  const card = (name: string) => el().querySelector<HTMLElement>(`article[aria-label="${name}"]`)!;
  const text = (scope: Element, selector: string) => scope.querySelector(selector)?.textContent!.replace(/\s+/g, ' ').trim();
  const button = (scope: Element, label: string) =>
    [...scope.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.includes(label))!;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const flushLists = async (data: Group[] = groups, invitations: Invitation[] = []) => {
    http.expectOne({ method: 'GET', url: '/api/groups' }).flush(data);
    http.expectOne({ method: 'GET', url: '/api/invitations/me' }).flush(invitations);
    await settle();
  };
  const open = async (data: Group[] = groups, invitations: Invitation[] = []) => {
    await harness.navigateByUrl('/groups');
    await settle();
    await flushLists(data, invitations);
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'groups', component: GroupsPage }]),
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('kartlar: üye sayısı, rol, bakiye yeşil alacak / kırmızı borç / ödeşik; detay linki', async () => {
    await open();

    const home = card('Ev arkadaşları');
    expect(text(home, '[data-testid=members]')).toBe('3 üye');
    expect(home.textContent).toContain('Sahip');
    expect(home.textContent).toContain('Kira ve faturalar');
    expect(text(home, '[data-testid=balance-label]')).toBe('Alacaklısın');
    expect(text(home, '[data-testid=balance]')).toBe('150,50 ₺');
    expect(home.querySelector('[data-testid=balance]')!.classList).toContain('text-income');
    expect(home.querySelector('a')!.getAttribute('href')).toBe('/groups/1');

    const trip = card('Bodrum tatili');
    expect(trip.textContent).not.toContain('Sahip');
    expect(text(trip, '[data-testid=balance-label]')).toBe('Borçlusun');
    expect(text(trip, '[data-testid=balance]')).toBe('320,00 ₺');
    expect(trip.querySelector('[data-testid=balance]')!.classList).toContain('text-expense');

    const office = card('Ofis yemeği');
    expect(text(office, '[data-testid=balance-label]')).toBe('Ödeşiksin');
    expect(office.querySelector('[data-testid=balance]')).toBeNull();
  });

  it('arşivlenmiş gruplar ayrı bölümde, rozetli', async () => {
    await open();

    const archived = el().querySelector('[data-testid=archived]')!;
    expect(archived.querySelector('article[aria-label="Eski ev"]')).not.toBeNull();
    expect(card('Eski ev').textContent).toContain('Arşivlendi');
    expect(archived.querySelector('article[aria-label="Ev arkadaşları"]')).toBeNull();
  });

  it('hiç grup ve davet yoksa boş durum; davet bölümü görünmez', async () => {
    await open([], []);

    expect(el().textContent).toContain('Henüz bir grubun yok');
    expect(el().querySelector('[data-testid=invitations]')).toBeNull();
  });

  it('bekleyen davet üstte; kabul edilince gruba katılınır, iki liste yenilenir', async () => {
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    await open(groups, [invitation]);

    const inv = card('Davet: Kayak');
    expect(inv.textContent).toContain('Ali Kaya davet etti');
    expect(inv.textContent).toContain('20 Aralık');
    button(inv, 'Kabul et').click();
    await settle();

    http.expectOne({ method: 'POST', url: '/api/invitations/40/accept' }).flush(group({ id: 8, name: 'Kayak' }));
    await settle();
    expect(success).toHaveBeenCalledWith('"Kayak" grubuna katıldın');
    await flushLists([...groups, group({ id: 8, name: 'Kayak' })], []);
    expect(card('Kayak')).not.toBeNull();
    expect(el().querySelector('[data-testid=invitations]')).toBeNull();
  });

  it('reddetmek onay ister; onaylanınca yalnızca davetler yenilenir', async () => {
    const ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    await open(groups, [invitation]);

    button(card('Davet: Kayak'), 'Reddet').click();
    await settle();

    expect(ask).toHaveBeenCalledWith(expect.objectContaining({ title: 'Davet reddedilsin mi?', danger: true }));
    http.expectOne({ method: 'POST', url: '/api/invitations/40/reject' }).flush(null);
    await settle();
    http.expectOne('/api/invitations/me').flush([]);
    http.expectNone('/api/groups');
    await settle();
    expect(el().querySelector('[data-testid=invitations]')).toBeNull();
  });

  it('reddetme onayından vazgeçilirse istek gitmez', async () => {
    vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(false);
    await open(groups, [invitation]);

    button(card('Davet: Kayak'), 'Reddet').click();
    await settle();

    http.expectNone('/api/invitations/40/reject');
  });

  it('grup oluşturunca davet kodu bildirilir, liste yenilenir', async () => {
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    await open();

    button(el(), 'Grup oluştur').click();
    await settle();
    const name = el().querySelector<HTMLInputElement>('#group-name')!;
    name.value = 'Kayak';
    name.dispatchEvent(new Event('input'));
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    await settle();

    http.expectOne({ method: 'POST', url: '/api/groups' })
      .flush(group({ id: 9, name: 'Kayak', myRole: 'OWNER', inviteCode: 'KAYAK234', memberCount: 1 }));
    await settle();
    expect(success).toHaveBeenCalledWith('"Kayak" grubu oluşturuldu', 'Davet kodu: KAYAK234. Üyeler bu kodla katılabilir.');
    expect(el().querySelector('.modal')).toBeNull();
    http.expectOne('/api/groups').flush(groups);
    http.expectNone('/api/invitations/me');
  });

  it('kod ile katıl penceresi açılır', async () => {
    await open();

    button(el(), 'Kod ile katıl').click();
    await settle();

    expect(el().querySelector('#invite-code')).not.toBeNull();
  });

  it('gruplar yüklenemezse hata ve tekrar dene', async () => {
    await harness.navigateByUrl('/groups');
    await settle();
    http.expectOne('/api/groups').flush({ status: 503, code: 'SERVICE_UNAVAILABLE', message: 'x' }, { status: 503, statusText: 'x' });
    http.expectOne('/api/invitations/me').flush([]);
    await settle();

    expect(el().textContent).toContain('Gruplar yüklenemedi.');
    button(el(), 'Tekrar dene').click();
    await settle();
    http.expectOne('/api/groups').flush(groups);
    await settle();
    expect(card('Ev arkadaşları')).not.toBeNull();
  });
});
