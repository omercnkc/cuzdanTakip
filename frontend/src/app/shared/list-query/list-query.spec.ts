import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import {
  createListQuery,
  dateField,
  enumField,
  isValidIsoDate,
  numberField,
  numberListField,
  stringField,
} from './list-query';

@Component({ template: '' })
class ListPage {
  readonly query = createListQuery({
    fields: {
      type: enumField(['INCOME', 'EXPENSE'] as const),
      categoryIds: numberListField(),
      startDate: dateField(),
      minAmount: numberField({ min: 0 }),
      q: stringField(),
    },
    sortable: ['transactionDate', 'amount'],
    defaultSort: { field: 'transactionDate', direction: 'desc' },
  });
}

describe('ListQuery', () => {
  let harness: RouterTestingHarness;
  let router: Router;

  const open = async (url: string) => (await harness.navigateByUrl(url, ListPage)).query;
  /** navigate asenkron: URL'nin güncellenmesini bekler */
  const settle = () => harness.fixture.whenStable();

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([{ path: 'expenses', component: ListPage }])] });
    router = TestBed.inject(Router);
    harness = await RouterTestingHarness.create();
  });

  it('URL boşken varsayılanları kullanır', async () => {
    const query = await open('/expenses');

    expect(query.state()).toEqual({
      filters: { type: null, categoryIds: null, startDate: null, minAmount: null, q: null },
      page: 0,
      size: 20,
      sort: { field: 'transactionDate', direction: 'desc' },
    });
    expect(query.activeFilterCount()).toBe(0);
  });

  it('URL deki değerleri tiplerine göre okur (sayfa yenilenince filtre korunur)', async () => {
    const query = await open('/expenses?type=EXPENSE&categoryIds=4,5&startDate=2026-11-01&minAmount=100.5&q=market&page=2&size=50&sort=amount,asc');

    expect(query.state()).toEqual({
      filters: { type: 'EXPENSE', categoryIds: [4, 5], startDate: '2026-11-01', minAmount: 100.5, q: 'market' },
      page: 2,
      size: 50,
      sort: { field: 'amount', direction: 'asc' },
    });
    expect(query.activeFilterCount()).toBe(5);
  });

  it('elle bozulmuş değerleri sessizce yok sayar', async () => {
    const query = await open('/expenses?type=XYZ&categoryIds=abc,-1,0&startDate=2026-02-30&minAmount=-5&page=abc&size=37&sort=userId,asc');

    expect(query.state().filters).toEqual({ type: null, categoryIds: null, startDate: null, minAmount: null, q: null });
    expect(query.state().page).toBe(0);
    expect(query.state().size).toBe(20);
    expect(query.state().sort).toEqual({ field: 'transactionDate', direction: 'desc' });
  });

  it('filtre değişince sayfa 0 a döner, diğer filtreler korunur', async () => {
    const query = await open('/expenses?type=EXPENSE&page=3');

    query.patch({ q: 'market' });
    await settle();

    expect(router.url).toBe('/expenses?type=EXPENSE&q=market');
    expect(query.state().page).toBe(0);
    expect(query.state().filters.q).toBe('market');
  });

  it('boş/null değer URL den kaldırılır', async () => {
    const query = await open('/expenses?type=EXPENSE&categoryIds=4&q=market');

    query.patch({ q: null, categoryIds: [] });
    await settle();

    expect(router.url).toBe('/expenses?type=EXPENSE');
  });

  it('clear tüm filtreleri siler, sayfa boyutu ve sıralama kalır', async () => {
    const query = await open('/expenses?type=EXPENSE&q=a&page=2&size=50&sort=amount,asc');

    query.clear();
    await settle();

    expect(router.url).toBe('/expenses?size=50&sort=amount,asc');
    expect(query.activeFilterCount()).toBe(0);
  });

  it('sayfa değişimi yalnızca page i değiştirir; ilk sayfa URL ye yazılmaz', async () => {
    const query = await open('/expenses?type=INCOME');

    query.setPage(2);
    await settle();
    expect(router.url).toBe('/expenses?type=INCOME&page=2');

    query.setPage(0);
    await settle();
    expect(router.url).toBe('/expenses?type=INCOME');
  });

  it('sayfa boyutu değişince ilk sayfaya döner; varsayılan boyut yazılmaz', async () => {
    const query = await open('/expenses?page=4');

    query.setSize(50);
    await settle();
    expect(router.url).toBe('/expenses?size=50');

    query.setSize(20);
    await settle();
    expect(router.url).toBe('/expenses');
  });

  it('sıralama: yeni alan önce azalan, ikinci tıkta artan; varsayılan URL ye yazılmaz', async () => {
    const query = await open('/expenses?page=1');

    query.toggleSort('amount');
    await settle();
    expect(router.url).toBe('/expenses?sort=amount,desc');

    query.toggleSort('amount');
    await settle();
    expect(query.state().sort).toEqual({ field: 'amount', direction: 'asc' });

    query.toggleSort('transactionDate');
    await settle();
    expect(router.url).toBe('/expenses');
  });

  it('beyaz listede olmayan alanla sıralama yapılmaz', async () => {
    const query = await open('/expenses');

    query.toggleSort('userId');
    await settle();

    expect(router.url).toBe('/expenses');
  });

  it('backend parametrelerini üretir', async () => {
    const query = await open('/expenses?type=EXPENSE&categoryIds=4,5&q=şeker&page=1');

    expect(query.toHttpParams().toString()).toBe(
      'page=1&size=20&sort=transactionDate,desc&type=EXPENSE&categoryIds=4,5&q=%C5%9Feker',
    );
  });

  it('geri/ileri gibi dış URL değişikliklerini de izler', async () => {
    const query = await open('/expenses');

    await router.navigateByUrl('/expenses?type=INCOME');

    expect(query.state().filters.type).toBe('INCOME');
    expect(query.activeFilterCount()).toBe(1);
  });
});

describe('alan tipleri', () => {
  it('takvimde olmayan tarihleri reddeder', () => {
    expect(isValidIsoDate('2024-02-29')).toBe(true);
    expect(isValidIsoDate('2026-02-29')).toBe(false);
    expect(isValidIsoDate('2026-13-01')).toBe(false);
    expect(isValidIsoDate('01.12.2026')).toBe(false);
  });

  it('kategori listesi tekrarları birleştirir ve sınırı uygular', () => {
    expect(numberListField().parse('4, 5,4')).toEqual([4, 5]);
    expect(numberListField(2).parse('1,2,3')).toEqual([1, 2]);
    expect(numberListField().format([4, 5])).toBe('4,5');
  });

  it('metin alanı boşlukları boş sayar ve uzunluğu keser', () => {
    expect(stringField().parse('   ')).toBeNull();
    expect(stringField(3).parse('abcdef')).toBe('abc');
  });
});
