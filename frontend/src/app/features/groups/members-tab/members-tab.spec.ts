import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { Component, LOCALE_ID, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import type { MockInstance } from 'vitest';
import { AuthService } from '../../../core/auth/auth.service';
import { ConfirmService } from '../../../core/services/confirm.service';
import { ToastService } from '../../../core/services/toast.service';
import { GroupDetailPage } from '../group-detail/group-detail-page';
import { Group, Invitation, Member } from '../group.models';
import { MembersTab } from './members-tab';

registerLocaleData(localeTr);

@Component({ template: 'gruplar' })
class GroupsStub {}

const ownerGroup: Group = {
  id: 5,
  name: 'Ev arkadaşları',
  description: 'Kira',
  status: 'ACTIVE',
  currency: 'TRY',
  ownerId: 1,
  myRole: 'OWNER',
  memberCount: 3,
  myBalance: 0,
  inviteCode: 'ABCD2345',
  createdAt: '2026-12-01T10:00:00Z',
};
const memberGroup: Group = { ...ownerGroup, ownerId: 2, myRole: 'MEMBER', inviteCode: null };
const member = (userId: number, displayName: string, balance: number, role: Member['role'] = 'MEMBER'): Member => ({
  userId,
  displayName,
  email: `${displayName.toLowerCase()}@example.com`,
  role,
  joinedAt: '2026-12-01T10:00:00Z',
  balance,
});
const members = [member(1, 'Ali Kaya', 0, 'OWNER'), member(2, 'Ayşe', 0), member(3, 'Can', -45.5)];
const invitation: Invitation = {
  id: 40,
  groupId: 5,
  groupName: 'Ev arkadaşları',
  inviterName: 'Ali Kaya',
  inviteeEmail: 'deniz@example.com',
  registered: false,
  status: 'PENDING',
  expiresAt: '2026-12-20T09:00:00Z',
  createdAt: '2026-12-13T09:00:00Z',
};

describe('MembersTab', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;
  let ask: MockInstance<ConfirmService['ask']>;

  const el = () => harness.routeNativeElement as HTMLElement;
  const norm = (s: string | null | undefined) => (s ?? '').replace(/\s+/g, ' ').trim();
  const button = (label: string) => [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => norm(b.textContent) === label);
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    TestBed.tick();
  };
  const flushShell = (g: Group, m: Member[] = members) => {
    http.expectOne({ method: 'GET', url: '/api/groups/5' }).flush(g);
    http.expectOne({ method: 'GET', url: '/api/groups/5/members' }).flush(m);
  };
  const open = async (g: Group = ownerGroup, m: Member[] = members, invitations: Invitation[] = [invitation]) => {
    await harness.navigateByUrl('/groups/5/members');
    await settle();
    flushShell(g, m);
    await settle();
    if (g.myRole === 'OWNER' && g.status === 'ACTIVE') {
      http.expectOne('/api/groups/5/invitations').flush(invitations);
      await settle();
    }
  };

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter(
          [
            { path: 'groups', component: GroupsStub },
            { path: 'groups/:id', component: GroupDetailPage, children: [{ path: 'members', component: MembersTab }] },
          ],
          withComponentInputBinding(),
        ),
        { provide: AuthService, useValue: { currentUser: signal({ id: 1 }) } },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
    ask = vi.spyOn(TestBed.inject(ConfirmService), 'ask').mockResolvedValue(true);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.verify());

  it('sahip: üyeler, bakiyeler, davet kodu, bekleyen davetler; bakiyesi olan üye çıkarılamaz', async () => {
    await open();
    const row = (name: string) => el().querySelector<HTMLElement>(`li[aria-label="Üye: ${name}"]`)!;
    expect(norm(row('Ali Kaya').textContent)).toContain('Ali Kaya (sen) Sahip');
    expect(row('Ali Kaya').querySelector('.avatar')!.textContent!.trim()).toBe('AK');
    expect(row('Ali Kaya').querySelector('[data-testid=member-actions]')).toBeNull();
    expect(norm(row('Can').querySelector('[data-testid=balance]')!.textContent)).toBe('−45,50 ₺');
    expect(el().querySelector<HTMLButtonElement>('button[aria-label="Çıkar: Can"]')!.disabled).toBe(true);
    expect(el().querySelector<HTMLButtonElement>('button[aria-label="Çıkar: Ayşe"]')!.disabled).toBe(false);

    expect(el().querySelector('[data-testid=invite-code]')!.textContent).toBe('ABCD2345');
    expect(norm(el().querySelector('[data-testid=invitations]')!.textContent)).toContain('deniz@example.com');
    expect(norm(el().querySelector('[data-testid=invitations]')!.textContent)).toContain('henüz kayıtlı değil');
    expect(norm(el().querySelector('[data-testid=leave-blocker]')!.textContent)).toContain('sahipliği başka bir üyeye devretmelisin');
    expect(button('Ayrıl')!.disabled).toBe(true);
  });

  it('kodu kopyala: panoya yazar', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    await open();
    button('Kopyala')!.click();
    await settle();
    expect(writeText).toHaveBeenCalledWith('ABCD2345');
    expect(success).toHaveBeenCalledWith('Davet kodu kopyalandı', 'ABCD2345');
  });

  it('kodu yenile: onaydan sonra POST, grup yenilenir', async () => {
    await open();
    button('Yenile')!.click();
    await settle();
    http.expectOne({ method: 'POST', url: '/api/groups/5/invite-code/regenerate' }).flush({ inviteCode: 'WXYZ6789' });
    await settle();
    flushShell({ ...ownerGroup, inviteCode: 'WXYZ6789' });
    await settle();
    expect(el().querySelector('[data-testid=invite-code]')!.textContent).toBe('WXYZ6789');
  });

  it('e-postayla davet: gövde kırpılır, davetler yenilenir; bekleyen davet hatası alanın altında', async () => {
    await open();
    const input = el().querySelector<HTMLInputElement>('#invite-email')!;
    input.value = ' eda@example.com ';
    input.dispatchEvent(new Event('input'));
    await settle();
    button('Davet et')!.click();
    await settle();
    let req = http.expectOne({ method: 'POST', url: '/api/groups/5/invitations' });
    expect(req.request.body).toEqual({ email: 'eda@example.com' });
    req.flush({ ...invitation, id: 41, inviteeEmail: 'eda@example.com', registered: true });
    await settle();
    http.expectOne('/api/groups/5/invitations').flush([invitation]);
    await settle();
    expect(input.value).toBe('');

    input.value = 'deniz@example.com';
    input.dispatchEvent(new Event('input'));
    await settle();
    button('Davet et')!.click();
    await settle();
    req = http.expectOne({ method: 'POST', url: '/api/groups/5/invitations' });
    req.flush(
      { code: 'INVITATION_ALREADY_PENDING', message: 'Bu e-postaya gönderilmiş bekleyen bir davet zaten var', status: 409 },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
    expect(el().querySelector('[data-testid=invite-card] .invalid-feedback')!.textContent).toContain('bekleyen bir davet zaten var');
  });

  it('daveti iptal et', async () => {
    await open();
    el().querySelector<HTMLButtonElement>('button[aria-label="Daveti iptal et: deniz@example.com"]')!.click();
    await settle();
    expect(ask.mock.calls[0][0].danger).toBe(true);
    http.expectOne({ method: 'DELETE', url: '/api/groups/5/invitations/40' }).flush(null);
    await settle();
    http.expectOne('/api/groups/5/invitations').flush([]);
    await settle();
    expect(el().querySelector('[data-testid=invitations]')).toBeNull();
  });

  it('üye çıkar ve sahiplik devri: onaydan sonra istek, grup ve üyeler yenilenir', async () => {
    await open();
    el().querySelector<HTMLButtonElement>('button[aria-label="Çıkar: Ayşe"]')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/groups/5/members/2' }).flush(null);
    await settle();
    flushShell(ownerGroup, [members[0], members[2]]);
    await settle();
    expect(el().querySelector('li[aria-label="Üye: Ayşe"]')).toBeNull();

    el().querySelector<HTMLButtonElement>('button[aria-label="Sahip yap: Can"]')!.click();
    await settle();
    expect(ask.mock.calls[1][0].message).toContain('Grubun yeni sahibi Can olacak');
    const req = http.expectOne({ method: 'PATCH', url: '/api/groups/5/owner' });
    expect(req.request.body).toEqual({ newOwnerId: 3 });
    req.flush(memberGroup);
    await settle();
    flushShell(memberGroup);
    await settle();
    // Artık normal üye: yönetim bölümleri kalktı
    expect(el().querySelector('[data-testid=invite-card]')).toBeNull();
    expect(el().querySelector('[data-testid=settings-card]')).toBeNull();
  });

  it('düzenle ve arşivle', async () => {
    await open();
    button('Düzenle')!.click();
    await settle();
    expect(el().querySelector<HTMLInputElement>('#group-name')!.value).toBe('Ev arkadaşları');
    el().querySelector('app-group-form-modal form')!.dispatchEvent(new Event('submit'));
    await settle();
    http.expectOne({ method: 'PUT', url: '/api/groups/5' }).flush(ownerGroup);
    await settle();
    expect(el().querySelector('app-group-form-modal')).toBeNull();
    flushShell(ownerGroup);
    await settle();

    button('Arşivle')!.click();
    await settle();
    http.expectOne({ method: 'DELETE', url: '/api/groups/5' }).flush(null);
    await settle();
    flushShell({ ...ownerGroup, status: 'ARCHIVED' });
    await settle();
    expect(el().textContent).toContain('Bu grup arşivlenmiş');
    expect(el().querySelector('[data-testid=settings-card]')).toBeNull();
    expect(el().querySelector('[data-testid=leave-card]')).toBeNull();
  });

  it('normal üye: yönetim yok; bakiyesi 0 ise ayrılır ve gruplara döner', async () => {
    await open(memberGroup);
    expect(el().querySelector('[data-testid=invite-card]')).toBeNull();
    expect(el().querySelector('[data-testid=member-actions]')).toBeNull();
    expect(button('Ayrıl')!.disabled).toBe(false);
    button('Ayrıl')!.click();
    await settle();
    http.expectOne({ method: 'POST', url: '/api/groups/5/leave' }).flush(null);
    await settle();
    expect(TestBed.inject(Router).url).toBe('/groups');
  });

  it('normal üye borçluysa ayrılamaz, nedeni yazılır', async () => {
    await open(memberGroup, [member(2, 'Ayşe', 45.5, 'OWNER'), member(1, 'Ali Kaya', -45.5)]);
    expect(norm(el().querySelector('[data-testid=leave-blocker]')!.textContent)).toContain('bakiyenin 0 olması gerekir');
    expect(button('Ayrıl')!.disabled).toBe(true);
  });
});
