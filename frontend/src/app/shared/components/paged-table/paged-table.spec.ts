import { Component, signal } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PageResponse } from '../../models/page-response.model';
import { Sort } from '../../list-query/list-query';
import { CategoryBadge } from '../category-badge/category-badge';
import { FilterPanel } from '../filter-panel/filter-panel';
import { SortHeader } from '../sort-header/sort-header';
import { PagedTable } from './paged-table';

const page = (totalElements: number): PageResponse<{ id: number }> => ({
  content: totalElements ? [{ id: 1 }] : [],
  page: 0,
  size: 20,
  totalElements,
  totalPages: Math.ceil(totalElements / 20),
  first: true,
  last: totalElements <= 20,
});

@Component({
  imports: [PagedTable, SortHeader, FilterPanel, CategoryBadge],
  template: `
    <app-filter-panel [activeCount]="active()" (clear)="cleared = cleared + 1">
      <input id="inside-panel" />
    </app-filter-panel>
    <app-paged-table [page]="data()" [loading]="loading()" emptyTitle="Henüz gider yok">
      <table class="table">
        <thead><tr>
          <th appSortHeader="amount" [sort]="sort()" (sortChange)="sorted.push($event)">Tutar</th>
          <th appSortHeader="transactionDate" [sort]="sort()" (sortChange)="sorted.push($event)">Tarih</th>
        </tr></thead>
        <tbody><tr><td><app-category-badge name="Market" icon="bi-cart" color="#F97316" /></td><td></td></tr></tbody>
      </table>
      <button empty id="add">Gider ekle</button>
    </app-paged-table>
  `,
})
class Host {
  readonly data = signal<PageResponse<{ id: number }> | null>(null);
  readonly loading = signal(true);
  readonly active = signal(0);
  readonly sort = signal<Sort>({ field: 'amount', direction: 'asc' });
  readonly sorted: string[] = [];
  cleared = 0;
}

describe('liste bileşenleri', () => {
  let fixture: ComponentFixture<Host>;
  const el = () => fixture.nativeElement as HTMLElement;
  const host = () => fixture.componentInstance;

  beforeEach(() => {
    fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
  });

  describe('PagedTable', () => {
    it('ilk yüklemede iskelet gösterir', () => {
      expect(el().querySelector('[aria-busy="true"] .placeholder')).not.toBeNull();
      expect(el().querySelector('table')).toBeNull();
    });

    it('sonuç yoksa boş durumu ve [empty] içeriğini gösterir', () => {
      host().data.set(page(0));
      host().loading.set(false);
      fixture.detectChanges();

      expect(el().textContent).toContain('Henüz gider yok');
      expect(el().querySelector('#add')).not.toBeNull();
      expect(el().querySelector('table')).toBeNull();
    });

    it('veri varken tabloyu ve sayfalamayı gösterir; yenilenirken eski veri soluk kalır', () => {
      host().data.set(page(45));
      host().loading.set(false);
      fixture.detectChanges();

      expect(el().querySelector('table')).not.toBeNull();
      expect(el().querySelector('#add')).toBeNull();
      expect(el().textContent).toContain('1–20 / 45 kayıt');

      host().loading.set(true);
      fixture.detectChanges();
      expect(el().querySelector('.table-wrapper.is-loading table')).not.toBeNull();
    });
  });

  describe('SortHeader', () => {
    beforeEach(() => {
      host().data.set(page(45));
      host().loading.set(false);
      fixture.detectChanges();
    });

    it('aktif sütunda yönü aria-sort ile bildirir', () => {
      const [amount, date] = el().querySelectorAll('th');
      expect(amount.getAttribute('aria-sort')).toBe('ascending');
      expect(date.getAttribute('aria-sort')).toBe('none');

      host().sort.set({ field: 'transactionDate', direction: 'desc' });
      fixture.detectChanges();
      expect(date.getAttribute('aria-sort')).toBe('descending');
    });

    it('tıklanınca alan adını bildirir', () => {
      el().querySelectorAll<HTMLButtonElement>('th button')[1].click();
      expect(host().sorted).toEqual(['transactionDate']);
    });
  });

  describe('FilterPanel', () => {
    it('aktif filtre yokken rozet gizli, Temizle pasif', () => {
      expect(el().querySelector('app-filter-panel .badge')).toBeNull();
      expect(clearButton().disabled).toBe(true);
    });

    it('aktif filtre sayısını gösterir ve Temizle yi bildirir', () => {
      host().active.set(3);
      fixture.detectChanges();

      expect(el().querySelector('app-filter-panel .badge')!.textContent!.trim()).toBe('3');
      clearButton().click();
      expect(host().cleared).toBe(1);
    });

    it('mobilde başlığa dokununca açılır', () => {
      const body = el().querySelector('#filter-panel-body')!;
      expect(body.classList).toContain('d-none');

      el().querySelector<HTMLButtonElement>('[aria-controls="filter-panel-body"]')!.click();
      fixture.detectChanges();

      expect(body.classList).not.toContain('d-none');
      expect(el().querySelector('#inside-panel')).not.toBeNull();
    });

    const clearButton = () =>
      [...el().querySelectorAll<HTMLButtonElement>('app-filter-panel button')].find((b) => b.textContent!.includes('Temizle'))!;
  });

  describe('CategoryBadge', () => {
    it('kategori adını, ikonunu ve rengini kullanır', () => {
      host().data.set(page(1));
      host().loading.set(false);
      fixture.detectChanges();

      const badge = el().querySelector<HTMLElement>('app-category-badge')!;
      expect(badge.textContent).toContain('Market');
      expect(badge.querySelector('.bi-cart')).not.toBeNull();
      expect(badge.style.getPropertyValue('--cat-color')).toBe('#F97316');
    });
  });
});
