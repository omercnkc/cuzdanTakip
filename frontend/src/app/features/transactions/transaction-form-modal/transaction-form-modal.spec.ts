import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TODAY } from '../../../shared/date/date-range';
import { Category, Transaction } from '../transaction.models';
import { amountValidator, TransactionFormModal } from './transaction-form-modal';
import { FormControl } from '@angular/forms';

const categories: Category[] = [
  { id: 1, name: 'Maaş', type: 'INCOME', icon: 'bi-cash', color: '#16A34A', system: true, active: true },
  { id: 4, name: 'Market', type: 'EXPENSE', icon: 'bi-cart', color: '#F97316', system: true, active: true },
  { id: 30, name: 'Eski Hobi', type: 'EXPENSE', icon: 'bi-tag', color: '#000000', system: false, active: false },
];

const existing: Transaction = {
  id: 9,
  type: 'EXPENSE',
  category: { id: 30, name: 'Eski Hobi', icon: 'bi-tag', color: '#000000' },
  amount: 45,
  currency: 'TRY',
  transactionDate: '2026-11-03',
  description: 'Boya',
  paymentMethod: 'CASH',
  source: 'MANUAL',
  sourceRefId: null,
  editable: true,
};

describe('TransactionFormModal', () => {
  let fixture: ComponentFixture<TransactionFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;

  const create = (transaction: Transaction | null = null) => {
    fixture = TestBed.createComponent(TransactionFormModal);
    fixture.componentRef.setInput('type', 'EXPENSE');
    fixture.componentRef.setInput('transaction', transaction);
    fixture.componentRef.setInput('categories', categories);
    fixture.detectChanges();
  };
  const fill = (selector: string, value: string) => {
    const field = el().querySelector<HTMLInputElement | HTMLSelectElement>(selector)!;
    field.value = value;
    field.dispatchEvent(new Event(field instanceof HTMLSelectElement ? 'change' : 'input'));
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };
  const options = () => [...el().querySelectorAll<HTMLOptionElement>('#tx-category option')].map((o) => o.textContent!.trim());

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: TODAY, useValue: () => new Date(2026, 11, 10) }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('yeni kayıtta yalnızca bu tipteki aktif kategoriler seçilebilir, tarih bugündür', () => {
    create();

    expect(options()).toEqual(['Kategori seçin', 'Market']);
    expect(el().querySelector<HTMLInputElement>('#tx-date')!.value).toBe('2026-12-10');
    expect(el().querySelector('.modal-title')!.textContent).toContain('Gider ekle');
  });

  it('eksik alanlarla gönderilmez, alan altı hatalar görünür', () => {
    create();
    submit();

    expect(el().querySelectorAll('app-field-error [role=alert]').length).toBe(2); // tutar + kategori
    http.expectNone('/api/transactions');
  });

  it('virgüllü tutarı noktaya çevirip string olarak gönderir; boş açıklama null olur', () => {
    create();
    const saved: Transaction[] = [];
    fixture.componentInstance.saved.subscribe((t) => saved.push(t));

    fill('#tx-amount', '1250,5');
    fill('#tx-category', el().querySelectorAll<HTMLOptionElement>('#tx-category option')[1].value);
    fill('#tx-description', '   ');
    submit();

    const request = http.expectOne({ method: 'POST', url: '/api/transactions' });
    expect(request.request.body).toEqual({
      type: 'EXPENSE', categoryId: 4, amount: '1250.5', transactionDate: '2026-12-10', description: null, paymentMethod: null,
    });
    request.flush({ ...existing, id: 50 });
    expect(saved.map((t) => t.id)).toEqual([50]);
  });

  it('düzenlemede değerler dolu gelir; kaydın kendi pasif kategorisi listede kalır', () => {
    create(existing);

    expect(el().querySelector<HTMLInputElement>('#tx-amount')!.value).toBe('45.00');
    expect(options()).toEqual(['Kategori seçin', 'Market', 'Eski Hobi (pasif)']);
    expect(el().querySelector<HTMLSelectElement>('#tx-category')!.selectedOptions[0].textContent).toContain('Eski Hobi');

    submit();
    const request = http.expectOne({ method: 'PUT', url: '/api/transactions/9' });
    expect(request.request.body.categoryId).toBe(30);
    expect(request.request.body.amount).toBe('45.00');
    request.flush(existing);
  });

  it('kategori hatası kategori alanının altında gösterilir', () => {
    create(existing);
    submit();

    http.expectOne('/api/transactions/9').flush(
      { status: 422, code: 'CATEGORY_INACTIVE', message: 'Bu kategori artık kullanılmıyor' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    fixture.detectChanges();

    const categoryField = el().querySelector('#tx-category')!.parentElement!;
    expect(categoryField.textContent).toContain('Bu kategori artık kullanılmıyor');
    expect(el().querySelector('.alert-danger')).toBeNull();
  });

  it('alana bağlanamayan hata formun üstünde gösterilir', () => {
    create(existing);
    submit();

    http.expectOne('/api/transactions/9').flush(
      { status: 409, code: 'TRANSACTION_NOT_EDITABLE', message: 'Bu kayıt grup harcaması üzerinden otomatik oluşturuldu' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    expect(el().querySelector('.alert-danger')!.textContent).toContain('otomatik oluşturuldu');
  });

  it('kaydedilirken pencere kapatılamaz', () => {
    create(existing);
    const closed: unknown[] = [];
    fixture.componentInstance.closed.subscribe(() => closed.push(1));

    submit();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(closed).toEqual([]);

    http.expectOne('/api/transactions/9').flush(existing);
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(closed).toEqual([1]);
  });
});

describe('amountValidator', () => {
  const check = (value: string) => amountValidator(new FormControl(value, { nonNullable: true }));

  it('backend kuralıyla aynı: > 0, en fazla 2 ondalık, 13 tam hane', () => {
    expect(check('1250,50')).toBeNull();
    expect(check('0.01')).toBeNull();
    expect(check('9999999999999.99')).toBeNull();
    expect(check('0')).toEqual({ message: "Tutar 0'dan büyük olmalı" });
    expect(check('12.345')).not.toBeNull();
    expect(check('-5')).not.toBeNull();
    expect(check('1.000,50')).not.toBeNull();
    expect(check('99999999999999')).not.toBeNull();
    expect(check('')).toBeNull(); // required ayrı
  });
});
