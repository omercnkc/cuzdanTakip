import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TODAY } from '../../../shared/date/date-range';
import { Category } from '../../transactions/transaction.models';
import { Bill } from '../bill.models';
import { BillFormModal } from './bill-form-modal';

const categories: Category[] = [
  { id: 1, name: 'Maaş', type: 'INCOME', icon: 'bi-cash', color: '#16A34A', system: true, active: true },
  { id: 12, name: 'Faturalar', type: 'EXPENSE', icon: 'bi-receipt', color: '#F59E0B', system: true, active: true },
  { id: 30, name: 'Eski Ev', type: 'EXPENSE', icon: 'bi-house', color: '#000000', system: false, active: false },
];

const existing: Bill = {
  id: 7,
  name: 'İnternet',
  category: { id: 30, name: 'Eski Ev', icon: 'bi-house', color: '#000000' },
  amount: 399.5,
  dueDate: '2026-12-31',
  dueDay: 31,
  status: 'PENDING',
  recurrence: 'MONTHLY',
  paidDate: null,
  paidAmount: null,
  paidTransactionId: null,
};

describe('BillFormModal', () => {
  let fixture: ComponentFixture<BillFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const field = <T extends HTMLElement = HTMLInputElement>(selector: string) => el().querySelector<T>(selector)!;

  const create = (bill: Bill | null = null) => {
    fixture = TestBed.createComponent(BillFormModal);
    fixture.componentRef.setInput('bill', bill);
    fixture.componentRef.setInput('categories', categories);
    fixture.detectChanges();
  };
  const fill = (selector: string, value: string) => {
    const input = field<HTMLInputElement | HTMLSelectElement>(selector);
    input.value = value;
    input.dispatchEvent(new Event(input instanceof HTMLSelectElement ? 'change' : 'input'));
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };
  const errors = () => [...el().querySelectorAll('.invalid-feedback')].map((e) => e.textContent!.trim());
  const options = () => [...el().querySelectorAll('#bill-category option')].map((o) => o.textContent!.trim());

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: TODAY, useValue: () => new Date(2026, 11, 11) }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('yeni: son ödeme bugün, tekrar kapalı; yalnızca aktif gider kategorileri', () => {
    create();

    expect(field('#bill-due').value).toBe('2026-12-11');
    expect(field('#bill-monthly').checked).toBe(false);
    expect(options()).toEqual(['Kategori seçin', 'Faturalar']);
    expect(el().querySelector('.modal-title')!.textContent).toBe('Fatura ekle');
  });

  it('gönderimde ad kırpılır, tutar normalize edilir; anahtar MONTHLY gönderir', () => {
    create();
    fill('#bill-name', '  Elektrik  ');
    fill('#bill-amount', '1234,5');
    fill('#bill-category', '1: 12');
    fill('#bill-due', '2026-12-20');
    field('#bill-monthly').click();
    submit();

    const request = http.expectOne({ method: 'POST', url: '/api/bills' });
    expect(request.request.body).toEqual({
      name: 'Elektrik',
      categoryId: 12,
      amount: '1234.5',
      dueDate: '2026-12-20',
      recurrence: 'MONTHLY',
    });
  });

  it('düzenleme: alanlar dolu, pasif kategori listede kalır, PUT gönderir', () => {
    create(existing);

    expect(el().querySelector('.modal-title')!.textContent).toBe('Faturayı düzenle');
    expect(field('#bill-name').value).toBe('İnternet');
    expect(field('#bill-amount').value).toBe('399.50');
    expect(field('#bill-due').value).toBe('2026-12-31');
    expect(field('#bill-monthly').checked).toBe(true);
    expect(options()).toEqual(['Kategori seçin', 'Faturalar', 'Eski Ev (pasif)']);

    field('#bill-monthly').click();
    submit();
    const request = http.expectOne({ method: 'PUT', url: '/api/bills/7' });
    expect(request.request.body).toEqual({
      name: 'İnternet',
      categoryId: 30,
      amount: '399.50',
      dueDate: '2026-12-31',
      recurrence: 'NONE',
    });
  });

  it('boş form gönderilmez: zorunlu alan hataları', () => {
    create();
    fill('#bill-due', '');
    submit();

    http.expectNone('/api/bills');
    expect(errors()).toEqual(['Bu alan boş olamaz', 'Bu alan boş olamaz', 'Bu alan boş olamaz', 'Bu alan boş olamaz']);
  });

  it('sunucunun kategori hatası kategori alanının altında, ödenmiş hatası form üstünde', () => {
    create();
    fill('#bill-name', 'Elektrik');
    fill('#bill-amount', '850');
    fill('#bill-category', '1: 12');
    submit();
    http.expectOne('/api/bills').flush(
      { code: 'BILL_CATEGORY_NOT_EXPENSE', message: 'Fatura için bir gider kategorisi seçilmeli' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    fixture.detectChanges();
    expect(el().querySelector('.alert-danger')).toBeNull();
    expect(errors()).toEqual(['Fatura için bir gider kategorisi seçilmeli']);

    fixture.destroy();
    create(existing);
    submit();
    http.expectOne('/api/bills/7').flush(
      { code: 'BILL_ALREADY_PAID', message: 'Bu fatura zaten ödenmiş' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();
    expect(el().querySelector('.alert-danger')!.textContent!.trim()).toBe('Bu fatura zaten ödenmiş');
  });
});
