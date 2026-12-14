import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Category } from '../../transactions/transaction.models';
import { CATEGORY_COLORS, CATEGORY_ICONS, COLOR_PATTERN, ICON_PATTERN } from '../category-options';
import { CategoryFormModal } from './category-form-modal';

const coffee: Category = { id: 40, name: 'Kahve', type: 'EXPENSE', icon: 'bi-cup-hot', color: '#6b4f3a', system: false, active: true };

describe('CategoryFormModal', () => {
  let fixture: ComponentFixture<CategoryFormModal>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;

  const create = (category: Category | null = null, defaultType: 'INCOME' | 'EXPENSE' = 'EXPENSE') => {
    fixture = TestBed.createComponent(CategoryFormModal);
    fixture.componentRef.setInput('category', category);
    fixture.componentRef.setInput('defaultType', defaultType);
    fixture.detectChanges();
  };
  const typeName = (value: string) => {
    const input = el().querySelector<HTMLInputElement>('#cat-name')!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
  };
  const submit = () => {
    el().querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  };
  const preview = () => el().querySelector('[data-testid=preview]')!;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('yeni kategoride tip açık sekmeden gelir; ikon ve renk seçimi gövdeye yansır', () => {
    create(null, 'INCOME');
    typeName('  Kira geliri ');
    el().querySelector<HTMLButtonElement>('[data-icon="bi-house"]')!.click();
    el().querySelector<HTMLButtonElement>('[aria-label="#14B8A6"]')!.click();
    fixture.detectChanges();
    submit();

    const request = http.expectOne({ method: 'POST', url: '/api/categories' });
    expect(request.request.body).toEqual({ name: 'Kira geliri', type: 'INCOME', icon: 'bi-house', color: '#14B8A6' });
    request.flush({ ...coffee, id: 41 });
  });

  it('scope=system: sistem kategorisi admin ucuna kaydedilir (ekle POST, düzenle PUT)', () => {
    fixture = TestBed.createComponent(CategoryFormModal);
    fixture.componentRef.setInput('scope', 'system');
    fixture.detectChanges();
    expect(el().querySelector('.modal-title')!.textContent).toContain('(sistem)');
    typeName('Eğitim');
    submit();
    const post = http.expectOne({ method: 'POST', url: '/api/admin/categories' });
    expect(post.request.body).toMatchObject({ name: 'Eğitim', type: 'EXPENSE' });
    post.flush({ id: 90 });

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(CategoryFormModal);
    fixture.componentRef.setInput('scope', 'system');
    fixture.componentRef.setInput('category', { id: 12, name: 'Market', type: 'EXPENSE', icon: 'bi-cart', color: '#16A34A' });
    fixture.detectChanges();
    typeName('Market & Gıda');
    submit();
    const put = http.expectOne({ method: 'PUT', url: '/api/admin/categories/12' });
    expect(put.request.body).toEqual({ name: 'Market & Gıda', icon: 'bi-cart', color: '#16A34A' });
    put.flush({ id: 12 });
  });

  it('önizleme yazdıkça güncellenir', () => {
    create();
    typeName('Kitap');
    el().querySelector<HTMLButtonElement>('[data-icon="bi-book"]')!.click();
    fixture.detectChanges();

    expect(preview().textContent).toContain('Kitap');
    expect(preview().querySelector('.bi-book')).not.toBeNull();
  });

  it('özel renk büyük harfe çevrilir', () => {
    create();
    const picker = el().querySelector<HTMLInputElement>('input[type=color]')!;
    picker.value = '#ab12cd';
    picker.dispatchEvent(new Event('input'));
    fixture.detectChanges();

    expect((preview() as HTMLElement).style.getPropertyValue('--cat-color')).toBe('#AB12CD');
  });

  it('ok tuşlarıyla ikon değiştirilebilir (radiogroup)', () => {
    create();
    const group = el().querySelector<HTMLElement>('.icon-grid')!;
    el().querySelector<HTMLButtonElement>('[data-icon="bi-cart"]')!.click();
    group.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight' }));
    fixture.detectChanges();

    expect(el().querySelector('[data-icon="bi-basket"]')!.getAttribute('aria-checked')).toBe('true');
  });

  it('boş adla gönderilmez', () => {
    create();
    submit();

    expect(el().textContent).toContain('Bu alan boş olamaz');
    http.expectNone('/api/categories');
  });

  it('düzenlemede tip kilitli ve PUT gövdesinde tip yok', () => {
    create(coffee);

    expect(el().querySelector<HTMLInputElement>('#cat-type-expense')!.disabled).toBe(true);
    expect(el().textContent).toContain('Tip sonradan değiştirilemez');
    expect(el().querySelector('[data-icon="bi-cup-hot"]')!.getAttribute('aria-checked')).toBe('true');

    typeName('Kahve & çay');
    submit();
    const request = http.expectOne({ method: 'PUT', url: '/api/categories/40' });
    expect(request.request.body).toEqual({ name: 'Kahve & çay', icon: 'bi-cup-hot', color: '#6B4F3A' });
    request.flush(coffee);
  });

  it('ad çakışması (409) ad alanının altında gösterilir', () => {
    create();
    typeName('Market');
    submit();

    http.expectOne('/api/categories').flush(
      { status: 409, code: 'CATEGORY_NAME_EXISTS', message: '"Market" adında bir kategori zaten var' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    expect(el().querySelector('#cat-name')!.parentElement!.textContent).toContain('"Market" adında bir kategori zaten var');
    expect(el().querySelector('.alert-danger')).toBeNull();
  });
});

describe('kategori seçenekleri', () => {
  it('ikonlar ve renkler backend desenlerine uyar, tekrar yok', () => {
    const icons = CATEGORY_ICONS.map((o) => o.icon);
    expect(icons.every((i) => ICON_PATTERN.test(i))).toBe(true);
    expect(new Set(icons).size).toBe(icons.length);
    expect(CATEGORY_COLORS.every((c) => COLOR_PATTERN.test(c) && c === c.toUpperCase())).toBe(true);
  });

  it('sistem kategorilerinin (V2 seed) ikonları seçilebilir', () => {
    const seedIcons = ['bi-cash-stack', 'bi-plus-circle', 'bi-three-dots', 'bi-cart', 'bi-receipt', 'bi-house',
      'bi-bus-front', 'bi-controller', 'bi-arrow-repeat', 'bi-heart-pulse', 'bi-people'];
    expect(seedIcons.filter((i) => !CATEGORY_ICONS.some((o) => o.icon === i))).toEqual([]);
  });
});
