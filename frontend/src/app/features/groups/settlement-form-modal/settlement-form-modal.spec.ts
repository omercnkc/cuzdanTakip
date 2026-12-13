import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ToastService } from '../../../core/services/toast.service';
import { MemberBalance, Settlement } from '../group.models';
import { SettlementFormModal } from './settlement-form-modal';

registerLocaleData(localeTr);

const balances: MemberBalance[] = [
  { userId: 2, displayName: 'Ayşe', balance: 150, active: true },
  { userId: 3, displayName: 'Can', balance: 50, active: true },
  { userId: 9, displayName: 'Deniz', balance: 30, active: false },
  { userId: 1, displayName: 'Ali', balance: -230, active: true },
];
const pendingToAyse: Settlement = {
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
};

describe('SettlementFormModal', () => {
  let fixture: ComponentFixture<SettlementFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const amount = () => el().querySelector<HTMLInputElement>('#settlement-amount')!;
  const save = () => el().querySelector<HTMLButtonElement>('button[type=submit]')!;
  const max = () => el().querySelector('[data-testid=max]')?.textContent!.replace(/\s+/g, ' ').trim();

  const create = (inputs: Partial<{ balances: MemberBalance[]; pending: Settlement[]; toUserId: number; suggestedAmount: number }> = {}) => {
    fixture = TestBed.createComponent(SettlementFormModal);
    fixture.componentRef.setInput('groupId', 5);
    fixture.componentRef.setInput('myUserId', 1);
    fixture.componentRef.setInput('balances', inputs.balances ?? balances);
    fixture.componentRef.setInput('pending', inputs.pending ?? []);
    if (inputs.toUserId !== undefined) fixture.componentRef.setInput('toUserId', inputs.toUserId);
    if (inputs.suggestedAmount !== undefined) fixture.componentRef.setInput('suggestedAmount', inputs.suggestedAmount);
    fixture.detectChanges();
  };
  const type = (value: string) => {
    amount().value = value;
    amount().dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: LOCALE_ID, useValue: 'tr-TR' }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('alıcılar: yalnız aktif alacaklılar; borcum gösterilir; ilk alacaklı ve ona ödenebilecek tutar seçili', () => {
    create();
    const options = [...el().querySelectorAll('#settlement-to option')].map((o) => o.textContent!.trim());
    expect(options).toEqual(['Ayşe · alacağı 150,00 ₺', 'Can · alacağı 50,00 ₺']);
    expect(el().querySelector('[data-testid=my-debt]')!.textContent).toBe('230,00 ₺');
    expect(amount().value).toBe('150,00');
    expect(max()).toContain('En fazla 150,00 ₺');
    expect(save().disabled).toBe(false);
  });

  it('kim kime satırından: önerilen tutar en fazla tutarla sınırlanır (onay bekleyen düşülür)', () => {
    create({ toUserId: 2, suggestedAmount: 150, pending: [pendingToAyse] });
    expect(amount().value).toBe('110,00');
    expect(max()).toContain('En fazla 110,00 ₺');
  });

  it('fazla tutar uyarı verir ve Bildir pasif; alıcı değişince tutar ona göre dolar', () => {
    create();
    type('160');
    expect(el().querySelector('.invalid-feedback')!.textContent).toContain('En fazla 150,00 ₺ ödeyebilirsin');
    expect(save().disabled).toBe(true);
    type('12,345');
    expect(el().querySelector('.invalid-feedback')!.textContent).toContain('Geçerli bir tutar');

    const select = el().querySelector<HTMLSelectElement>('#settlement-to')!;
    select.selectedIndex = 1;
    select.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    expect(amount().value).toBe('50,00');
    expect(save().disabled).toBe(false);
  });

  it('bildir: istek gövdesi ve toast', () => {
    const success = vi.spyOn(TestBed.inject(ToastService), 'success');
    create();
    type('100,5');
    const note = el().querySelector<HTMLInputElement>('#settlement-note')!;
    note.value = '  IBAN  ';
    note.dispatchEvent(new Event('input'));
    let saved: Settlement | undefined;
    fixture.componentInstance.saved.subscribe((s) => (saved = s));
    el().querySelector('form')!.dispatchEvent(new Event('submit'));

    const req = http.expectOne({ method: 'POST', url: '/api/groups/5/settlements' });
    expect(req.request.body).toEqual({ toUserId: 2, amount: '100.50', note: 'IBAN' });
    req.flush({ ...pendingToAyse, id: 71, amount: 100.5 });
    expect(saved?.id).toBe(71);
    expect(success).toHaveBeenCalledWith('Ödeme bildirildi', 'Ayşe onaylayınca bakiyene işlenecek.');
  });

  it('sunucu SETTLEMENT_EXCEEDS_DEBT: tutar alanının altında', () => {
    create();
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/groups/5/settlements').flush(
      { code: 'SETTLEMENT_EXCEEDS_DEBT', message: 'Ödenen tutar borçtan fazla olamaz (en fazla 90.00)', status: 422 },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    fixture.detectChanges();
    expect(el().textContent).toContain('Ödenen tutar borçtan fazla olamaz (en fazla 90.00)');
    expect(el().querySelector('.alert-danger')).toBeNull();
  });

  it('alacaklı yoksa bilgi gösterilir, Bildir pasif', () => {
    create({ balances: [{ userId: 1, displayName: 'Ali', balance: 0, active: true }] });
    expect(el().textContent).toContain('Bu grupta alacaklı kimse yok');
    expect(save().disabled).toBe(true);
  });
});
