import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { TODAY } from '../../../shared/date/date-range';
import { Category } from '../../transactions/transaction.models';
import { Subscription } from '../subscription.models';
import { SubscriptionFormModal } from './subscription-form-modal';

const categories: Category[] = [
  { id: 1, name: 'Maaş', type: 'INCOME', icon: 'bi-cash', color: '#16A34A', system: true, active: true },
  { id: 9, name: 'Abonelik', type: 'EXPENSE', icon: 'bi-arrow-repeat', color: '#6366F1', system: true, active: true },
  { id: 30, name: 'Eski Dijital', type: 'EXPENSE', icon: 'bi-tv', color: '#000000', system: false, active: false },
];

const existing: Subscription = {
  id: 7,
  name: 'Netflix',
  category: { id: 30, name: 'Eski Dijital', icon: 'bi-tv', color: '#000000' },
  amount: 229.9,
  currency: 'TRY',
  billingCycle: 'MONTHLY',
  startDate: '2026-01-31',
  nextBillingDate: '2026-12-31',
  endDate: null,
  reminderDaysBefore: 5,
  autoCreateExpense: false,
  status: 'ACTIVE',
  monthlyCost: 229.9,
};

describe('SubscriptionFormModal', () => {
  let fixture: ComponentFixture<SubscriptionFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const field = <T extends HTMLElement = HTMLInputElement>(selector: string) => el().querySelector<T>(selector)!;

  const create = (subscription: Subscription | null = null) => {
    fixture = TestBed.createComponent(SubscriptionFormModal);
    fixture.componentRef.setInput('subscription', subscription);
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
  const options = () => [...el().querySelectorAll('#sub-category option')].map((o) => o.textContent!.trim());

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: TODAY, useValue: () => new Date(2026, 11, 11) }],
    });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('yeni: varsayılanlar (aylık, bugün, 3 gün, gider ekle açık); yalnızca aktif gider kategorileri', () => {
    create();

    expect(field('#sub-cycle-MONTHLY').checked).toBe(true);
    expect(field('#sub-start').value).toBe('2026-12-11');
    expect(field('#sub-reminder').value).toBe('3');
    expect(field('#sub-auto').checked).toBe(true);
    expect(options()).toEqual(['Kategori seçin', 'Abonelik']);
  });

  it('gönderimde tutar normalize edilir, boş bitiş null gider', () => {
    create();
    fill('#sub-name', '  Spotify  ');
    fill('#sub-amount', '59,9');
    fill('#sub-category', '1: 9');
    field('#sub-cycle-YEARLY').click();
    fill('#sub-start', '2027-01-31');
    submit();

    const request = http.expectOne({ method: 'POST', url: '/api/subscriptions' });
    expect(request.request.body).toEqual({
      name: 'Spotify',
      categoryId: 9,
      amount: '59.9',
      billingCycle: 'YEARLY',
      startDate: '2027-01-31',
      endDate: null,
      reminderDaysBefore: 3,
      autoCreateExpense: true,
    });
  });

  it('düzenleme: alanlar dolu, pasif kategori listede kalır, PUT gönderir', () => {
    create(existing);

    expect(field('#sub-name').value).toBe('Netflix');
    expect(field('#sub-amount').value).toBe('229.90');
    expect(field('#sub-reminder').value).toBe('5');
    expect(field('#sub-auto').checked).toBe(false);
    expect(options()).toEqual(['Kategori seçin', 'Abonelik', 'Eski Dijital (pasif)']);

    submit();
    const request = http.expectOne({ method: 'PUT', url: '/api/subscriptions/7' });
    expect(request.request.body).toMatchObject({ categoryId: 30, amount: '229.90', autoCreateExpense: false });
  });

  it('bitiş başlangıçtan önceyse gönderilmez; düzeltilince hata kalkar', () => {
    create();
    fill('#sub-name', 'Dergi');
    fill('#sub-amount', '40');
    fill('#sub-category', '1: 9');
    fill('#sub-start', '2026-12-11');
    fill('#sub-end', '2026-12-10');
    submit();

    http.expectNone('/api/subscriptions');
    expect(errors()).toEqual(['Bitiş tarihi başlangıç tarihinden önce olamaz']);

    fill('#sub-end', '2026-12-11');
    fixture.detectChanges();
    expect(errors()).toEqual([]);
  });

  it('hatırlatma günü 0–30 arası; boş form zorunlu alan hataları', () => {
    create();
    fill('#sub-reminder', '31');
    submit();

    http.expectNone('/api/subscriptions');
    expect(errors()).toEqual(['Bu alan boş olamaz', 'Bu alan boş olamaz', 'Bu alan boş olamaz', 'En fazla 30 olabilir']);
  });

  it('sunucunun kategori hatası kategori alanının altında gösterilir', () => {
    create();
    fill('#sub-name', 'Netflix');
    fill('#sub-amount', '229,99');
    fill('#sub-category', '1: 9');
    submit();

    http.expectOne('/api/subscriptions').flush(
      { code: 'CATEGORY_INACTIVE', message: 'Seçilen kategori artık kullanılmıyor, başka bir kategori seçin' },
      { status: 422, statusText: 'Unprocessable Content' },
    );
    fixture.detectChanges();

    expect(el().querySelector('.alert-danger')).toBeNull();
    expect(errors()).toEqual(['Seçilen kategori artık kullanılmıyor, başka bir kategori seçin']);
  });
});
