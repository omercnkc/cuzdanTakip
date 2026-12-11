import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TODAY } from '../../../shared/date/date-range';
import { Bill, BillPayResponse } from '../bill.models';
import { BillPayModal } from './bill-pay-modal';

registerLocaleData(localeTr);

const unpaid: Bill = {
  id: 3,
  name: 'Elektrik',
  category: { id: 12, name: 'Faturalar', icon: 'bi-receipt', color: '#F59E0B' },
  amount: 850.4,
  dueDate: '2026-12-08',
  dueDay: 8,
  status: 'OVERDUE',
  recurrence: 'NONE',
  paidDate: null,
  paidAmount: null,
  paidTransactionId: null,
};

describe('BillPayModal', () => {
  let fixture: ComponentFixture<BillPayModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const field = <T extends HTMLElement = HTMLInputElement>(selector: string) => el().querySelector<T>(selector)!;

  const create = (bill: Bill = unpaid) => {
    fixture = TestBed.createComponent(BillPayModal);
    fixture.componentRef.setInput('bill', bill);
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

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: TODAY, useValue: () => new Date(2026, 11, 11) },
        { provide: LOCALE_ID, useValue: 'tr-TR' },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('tutar fatura tutarı, tarih bugün (en fazla bugün) ile dolu gelir', () => {
    create();

    expect(el().textContent).toContain('fatura tutarı 850,40 ₺');
    expect(field('#pay-amount').value).toBe('850.40');
    expect(field('#pay-date').value).toBe('2026-12-11');
    expect(field('#pay-date').getAttribute('max')).toBe('2026-12-11');
    expect(field<HTMLSelectElement>('#pay-method').selectedOptions[0].textContent!.trim()).toBe('Belirtilmedi');
    expect(field('[data-testid=pay-note]').textContent).not.toContain('gelecek ayın');
  });

  it('değiştirilen tutar, tarih ve yöntem gönderilir; yanıt paid ile dışarı verilir', () => {
    create();
    const paid: BillPayResponse[] = [];
    fixture.componentInstance.paid.subscribe((r) => paid.push(r));

    fill('#pay-amount', '820,5');
    fill('#pay-date', '2026-12-09');
    fill('#pay-method', '2: CARD');
    submit();

    const request = http.expectOne({ method: 'POST', url: '/api/bills/3/pay' });
    expect(request.request.body).toEqual({ paidAmount: '820.5', paidDate: '2026-12-09', paymentMethod: 'CARD' });
    const response: BillPayResponse = { bill: { ...unpaid, status: 'PAID' }, transactionId: 70, nextBill: null };
    request.flush(response);

    expect(paid).toEqual([response]);
  });

  it('gelecek tarih ve boş tutar gönderilmez', () => {
    create();
    fill('#pay-amount', '');
    fill('#pay-date', '2026-12-12');
    submit();

    http.expectNone('/api/bills/3/pay');
    expect(errors()).toEqual(['Bu alan boş olamaz', 'Ödeme tarihi bugünden sonra olamaz']);
  });

  it('zaten ödenmiş (409) hatası form üstünde gösterilir', () => {
    create();
    submit();
    http.expectOne('/api/bills/3/pay').flush(
      { code: 'BILL_ALREADY_PAID', message: 'Bu fatura zaten ödenmiş' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    expect(el().querySelector('.alert-danger')!.textContent!.trim()).toBe('Bu fatura zaten ödenmiş');
  });

  it('her ay tekrarlanan faturada sonraki ayın açılacağı söylenir', () => {
    create({ ...unpaid, recurrence: 'MONTHLY' });
    expect(field('[data-testid=pay-note]').textContent).toContain('gelecek ayın faturası otomatik açılır');
  });
});
