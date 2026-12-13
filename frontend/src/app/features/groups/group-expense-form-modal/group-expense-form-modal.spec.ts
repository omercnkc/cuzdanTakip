import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TODAY } from '../../../shared/date/date-range';
import { GroupExpense, Member } from '../group.models';
import { GroupExpenseFormModal } from './group-expense-form-modal';

registerLocaleData(localeTr);

const member = (userId: number, displayName: string): Member => ({
  userId,
  displayName,
  email: `${userId}@example.com`,
  role: userId === 1 ? 'OWNER' : 'MEMBER',
  joinedAt: '2026-12-01T10:00:00Z',
  balance: 0,
});
const members = [member(1, 'Ali'), member(2, 'Ayşe'), member(3, 'Can')];

const existing: GroupExpense = {
  id: 50,
  description: 'Taksi',
  amount: 90,
  currency: 'TRY',
  category: 'TRAVEL',
  expenseDate: '2026-12-05',
  splitType: 'EXACT',
  paidByUserId: 2,
  paidByName: 'Ayşe',
  editable: true,
  createdAt: '2026-12-05T10:00:00Z',
  createdBy: 2,
  createdByName: 'Ayşe',
  updatedAt: '2026-12-05T10:00:00Z',
  shares: [
    { userId: 1, displayName: 'Ali', amount: 30, percent: null },
    { userId: 2, displayName: 'Ayşe', amount: 30, percent: null },
    { userId: 9, displayName: 'Deniz', amount: 30, percent: null },
  ],
};

describe('GroupExpenseFormModal', () => {
  let fixture: ComponentFixture<GroupExpenseFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;

  const create = (expense: GroupExpense | null = null) => {
    fixture = TestBed.createComponent(GroupExpenseFormModal);
    fixture.componentRef.setInput('groupId', 5);
    fixture.componentRef.setInput('members', members);
    fixture.componentRef.setInput('myUserId', 1);
    fixture.componentRef.setInput('expense', expense);
    fixture.detectChanges();
  };
  const fill = (selector: string, value: string) => {
    const field = el().querySelector<HTMLInputElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };
  const choose = (type: 'EQUAL' | 'EXACT' | 'PERCENTAGE') => {
    el().querySelector<HTMLInputElement>(`#split-${type}`)!.click();
    fixture.detectChanges();
  };
  const toggle = (userId: number) => {
    el().querySelector<HTMLInputElement>(`#share-${userId}`)!.click();
    fixture.detectChanges();
  };
  const status = () => el().querySelector('[data-testid=split-status]')!.textContent!.replace(/\s+/g, ' ').trim();
  const row = (name: string) => el().querySelector<HTMLElement>(`li[aria-label="Pay: ${name}"]`)!;
  const preview = (name: string) => row(name).querySelector('[data-testid=preview]')!.textContent!.trim();
  const saveButton = () => el().querySelector<HTMLButtonElement>('button[type=submit]')!;
  const clickButton = (label: string) => {
    [...el().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.trim() === label)!.click();
    fixture.detectChanges();
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: TODAY, useValue: () => new Date(2026, 11, 13) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('yeni harcama: herkes seçili, ödeyen ben, bugün; eşit bölüşte artan kuruş ödeyene', () => {
    create();
    expect(el().querySelector('.modal-title')!.textContent).toContain('Harcama ekle');
    expect(el().querySelector<HTMLSelectElement>('#expense-payer')!.selectedOptions[0].textContent).toContain('Ali (sen)');
    expect(el().querySelector<HTMLInputElement>('#expense-date')!.value).toBe('2026-12-13');
    expect(saveButton().disabled).toBe(true); // tutar yok

    fill('#expense-description', 'Market');
    fill('#expense-amount', '100');
    expect(status()).toContain('3 kişi · kişi başı 33,33 ₺');
    expect(preview('Ali')).toBe('33,34 ₺');
    expect(preview('Ayşe')).toBe('33,33 ₺');
    expect(saveButton().disabled).toBe(false);

    submit();
    const req = http.expectOne({ method: 'POST', url: '/api/groups/5/expenses' });
    expect(req.request.body).toEqual({
      description: 'Market',
      amount: '100.00',
      paidByUserId: 1,
      category: 'OTHER',
      expenseDate: '2026-12-13',
      splitType: 'EQUAL',
      participantIds: [1, 2, 3],
      shares: null,
    });
    req.flush({ ...existing, id: 51 });
  });

  it('eşit: kimse seçili değilse uyarı ve Kaydet pasif; Herkes kısayolu geri seçer', () => {
    create();
    fill('#expense-amount', '60');
    clickButton('Hiç kimse');
    expect(status()).toContain('En az bir kişi seçilmeli');
    expect(saveButton().disabled).toBe(true);

    toggle(2);
    toggle(3);
    expect(status()).toContain('2 kişi · kişi başı 30,00 ₺');
    expect(preview('Ali')).toBe('');
    clickButton('Herkes');
    expect(status()).toContain('3 kişi · kişi başı 20,00 ₺');
  });

  it('tutar: kalan canlı gösterilir, fazla olunca uyarır; toplam tutunca kaydeder', () => {
    create();
    fill('#expense-description', 'Yemek');
    fill('#expense-amount', '100');
    choose('EXACT');
    expect(status()).toContain('Dağıtılan 0,00 ₺ / 100,00 ₺ · Kalan 100,00 ₺');

    fill('#share-1', '50');
    expect(status()).toContain('Kalan 50,00 ₺');
    expect(saveButton().disabled).toBe(true);

    fill('#share-2', '60,5');
    expect(status()).toContain('10,50 ₺ fazla');
    expect(el().querySelector('[data-testid=split-status]')!.classList).toContain('text-danger');

    fill('#share-2', '12,345');
    expect(row('Ayşe').querySelector('input')!.classList).toContain('is-invalid');
    expect(saveButton().disabled).toBe(true);

    fill('#share-2', '50');
    expect(status()).toContain('Kalan 0,00 ₺');
    expect(el().querySelector('[data-testid=split-status]')!.classList).toContain('text-success');
    expect(saveButton().disabled).toBe(false);

    submit();
    const req = http.expectOne('/api/groups/5/expenses');
    expect(req.request.body.participantIds).toBeNull();
    expect(req.request.body.shares).toEqual([
      { userId: 1, amount: '50.00', percent: null },
      { userId: 2, amount: '50.00', percent: null },
    ]);
    req.flush({ ...existing, id: 52 });
  });

  it('yüzde: Eşit dağıt %100 doldurur, önizleme kuruşu ödeyene verir', () => {
    create();
    fill('#expense-description', 'Bilet');
    fill('#expense-amount', '10');
    choose('PERCENTAGE');
    expect(status()).toContain('Toplam %0 · Kalan %100');
    expect(saveButton().disabled).toBe(true);

    clickButton('Eşit dağıt');
    expect(el().querySelector<HTMLInputElement>('#share-1')!.value).toBe('33,34');
    expect(el().querySelector<HTMLInputElement>('#share-2')!.value).toBe('33,33');
    expect(status()).toContain('Toplam %100 · Kalan %0');
    expect(preview('Ali')).toBe('3,34 ₺');
    expect(preview('Can')).toBe('3,33 ₺');

    fill('#share-3', '40');
    expect(status()).toContain('%6,67 fazla');
    expect(saveButton().disabled).toBe(true);
    fill('#share-3', '33,33');

    submit();
    const req = http.expectOne('/api/groups/5/expenses');
    expect(req.request.body.shares).toEqual([
      { userId: 1, amount: null, percent: '33.34' },
      { userId: 2, amount: null, percent: '33.33' },
      { userId: 3, amount: null, percent: '33.33' },
    ]);
    req.flush({ ...existing, id: 53 });
  });

  it('düzenleme: paylar dolu gelir; ayrılan üyenin payı varsa uyarı, boşaltınca PUT', () => {
    create(existing);
    expect(el().querySelector('.modal-title')!.textContent).toContain('Harcamayı düzenle');
    expect(el().querySelector<HTMLInputElement>('#expense-amount')!.value).toBe('90,00');
    expect(el().querySelector<HTMLInputElement>('#share-9')!.value).toBe('30,00');
    expect(row('Deniz').textContent).toContain('ayrıldı');
    expect(el().textContent).toContain('Gruptan ayrılan kişilere pay verilemez');
    expect(saveButton().disabled).toBe(true);

    fill('#share-9', '');
    fill('#share-3', '30');
    expect(saveButton().disabled).toBe(false);

    submit();
    const req = http.expectOne({ method: 'PUT', url: '/api/groups/5/expenses/50' });
    expect(req.request.body.paidByUserId).toBe(2);
    expect(req.request.body.shares.map((s: { userId: number }) => s.userId)).toEqual([1, 2, 3]);
    req.flush(existing);
  });

  it('sunucu hatası form üstünde gösterilir', () => {
    create();
    fill('#expense-description', 'Market');
    fill('#expense-amount', '30');
    submit();
    http.expectOne('/api/groups/5/expenses').flush(
      { code: 'GROUP_EXPENSE_USER_NOT_MEMBER', message: 'Seçilen kişi grubun üyesi değil', status: 422 },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    fixture.detectChanges();
    expect(el().querySelector('.alert-danger')!.textContent).toContain('Seçilen kişi grubun üyesi değil');
    expect(saveButton().disabled).toBe(false);
  });
});
