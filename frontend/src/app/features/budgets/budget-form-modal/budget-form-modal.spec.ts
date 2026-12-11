import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Category } from '../../transactions/transaction.models';
import { BudgetStatus } from '../budget.models';
import { BudgetFormModal, BudgetScope } from './budget-form-modal';

const categories: Category[] = [
  { id: 5, name: 'Market', type: 'EXPENSE', icon: 'bi-cart', color: '#F97316', system: true, active: true },
  { id: 6, name: 'Ulaşım', type: 'EXPENSE', icon: 'bi-bus-front', color: '#0EA5E9', system: true, active: true },
  { id: 8, name: 'Eğlence', type: 'EXPENSE', icon: 'bi-controller', color: '#EC4899', system: true, active: true },
  { id: 30, name: 'Eski', type: 'EXPENSE', icon: 'bi-tag', color: '#000000', system: false, active: false },
];

const marketBudget: BudgetStatus = {
  id: 3,
  category: { id: 5, name: 'Market', icon: 'bi-cart', color: '#F97316' },
  period: '2026-12',
  limitAmount: 5000,
  alertThreshold: 75,
  spent: 4250.5,
  remaining: 749.5,
  percent: 85,
  level: 'WARNING',
};

describe('BudgetFormModal', () => {
  let fixture: ComponentFixture<BudgetFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const field = <T extends HTMLElement = HTMLInputElement>(selector: string) => el().querySelector<T>(selector)!;

  const create = (options: { budget?: BudgetStatus; taken?: (number | null)[]; scope?: BudgetScope } = {}) => {
    fixture = TestBed.createComponent(BudgetFormModal);
    fixture.componentRef.setInput('budget', options.budget ?? null);
    fixture.componentRef.setInput('period', '2026-12');
    fixture.componentRef.setInput('categories', categories);
    fixture.componentRef.setInput('taken', options.taken ?? []);
    fixture.componentRef.setInput('scope', options.scope ?? null);
    fixture.detectChanges();
  };
  const fill = (selector: string, value: string) => {
    const input = field<HTMLInputElement | HTMLSelectElement>(selector);
    input.value = value;
    input.dispatchEvent(new Event(input instanceof HTMLSelectElement ? 'change' : 'input'));
    fixture.detectChanges();
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };
  const errors = () => [...el().querySelectorAll('.invalid-feedback')].map((e) => e.textContent!.trim());
  const options = () => [...el().querySelectorAll('#budget-category option')].map((o) => o.textContent!.trim());

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('toplam bütçe yoksa toplam seçili açılır; ay başlıkta, eşik 80', () => {
    create();

    expect(field('#budget-scope-TOTAL').checked).toBe(true);
    expect(el().querySelector('#budget-category')).toBeNull();
    expect(field('[data-testid=period]').textContent!.trim()).toBe('Aralık 2026');
    expect(field('#budget-threshold').value).toBe('80');
  });

  it('toplam bütçe: kategori null, seçili ay ve normalize limit gönderilir', () => {
    create();
    fill('#budget-limit', '20000,5');
    submit();

    expect(http.expectOne({ method: 'POST', url: '/api/budgets' }).request.body).toEqual({
      categoryId: null,
      period: '2026-12',
      limitAmount: '20000.5',
      alertThreshold: 80,
    });
  });

  it('toplam bütçe varsa tür kilitli kategori; bütçesi olan ve pasif kategoriler listelenmez', () => {
    create({ taken: [null, 5] });

    expect(field('#budget-scope-CATEGORY').checked).toBe(true);
    expect(field('#budget-scope-TOTAL').disabled).toBe(true);
    expect(el().textContent).toContain('Bu ay için toplam bütçe zaten var.');
    expect(options()).toEqual(['Kategori seçin', 'Ulaşım', 'Eğlence']);

    fill('#budget-category', '2: 8');
    fill('#budget-limit', '1000');
    fill('#budget-threshold', '90');
    submit();
    expect(http.expectOne('/api/budgets').request.body).toEqual({
      categoryId: 8,
      period: '2026-12',
      limitAmount: '1000',
      alertThreshold: 90,
    });
  });

  it('kategori türünde kategori zorunlu; eşik 1–100', () => {
    create({ scope: 'CATEGORY' });
    fill('#budget-limit', '500');
    fill('#budget-threshold', '0');
    submit();

    http.expectNone('/api/budgets');
    expect(errors()).toEqual(['Bu alan boş olamaz', 'En az 1 olmalıdır']);
  });

  it('düzenleme: yalnızca limit ve eşik, PUT gönderir', () => {
    create({ budget: marketBudget, taken: [5] });

    expect(el().querySelector('.modal-title')!.textContent).toBe('Market bütçesini düzenle');
    expect(el().querySelector('#budget-scope-TOTAL')).toBeNull();
    expect(el().querySelector('#budget-category')).toBeNull();
    expect(field('#budget-limit').value).toBe('5000.00');
    expect(field('#budget-threshold').value).toBe('75');

    fill('#budget-limit', '6000');
    submit();
    expect(http.expectOne({ method: 'PUT', url: '/api/budgets/3' }).request.body).toEqual({
      limitAmount: '6000',
      alertThreshold: 75,
    });
  });

  it('"zaten var" hatası kategori alanının altında gösterilir', () => {
    create({ scope: 'CATEGORY' });
    fill('#budget-category', '1: 5');
    fill('#budget-limit', '500');
    submit();
    http.expectOne('/api/budgets').flush(
      { code: 'BUDGET_ALREADY_EXISTS', message: 'Market için bu ayda zaten bir bütçe var' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    expect(el().querySelector('.alert-danger')).toBeNull();
    expect(errors()).toEqual(['Market için bu ayda zaten bir bütçe var']);
  });
});
