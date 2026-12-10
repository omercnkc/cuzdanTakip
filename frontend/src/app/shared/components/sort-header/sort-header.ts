import { Component, computed, input, output } from '@angular/core';
import { Sort } from '../../list-query/list-query';

/**
 * Sıralanabilir tablo başlığı. Tıklanınca alan adını bildirir; yönü ListQuery.toggleSort belirler.
 *   <th appSortHeader="amount" [sort]="query.state().sort" (sortChange)="query.toggleSort($event)">Tutar</th>
 * Ekran okuyucular için th üzerinde aria-sort güncellenir.
 */
@Component({
  selector: 'th[appSortHeader]',
  host: { '[attr.aria-sort]': 'ariaSort()' },
  template: `
    <button type="button" class="sort-button" (click)="sortChange.emit(field())">
      <ng-content />
      <i class="bi ms-1" [class]="icon()" aria-hidden="true"></i>
    </button>
  `,
  styles: `
    .sort-button { all: unset; cursor: pointer; display: inline-flex; align-items: center; white-space: nowrap; }
    .sort-button:focus-visible { outline: 2px solid var(--bs-primary); outline-offset: 2px; border-radius: 2px; }
    .bi-arrow-down-up { opacity: .35; }
  `,
})
export class SortHeader {
  readonly field = input.required<string>({ alias: 'appSortHeader' });
  readonly sort = input.required<Sort>();
  readonly sortChange = output<string>();

  private readonly active = computed(() => this.sort().field === this.field());

  protected readonly icon = computed(() => {
    if (!this.active()) return 'bi-arrow-down-up';
    return this.sort().direction === 'asc' ? 'bi-sort-up' : 'bi-sort-down';
  });

  protected readonly ariaSort = computed(() => {
    if (!this.active()) return 'none';
    return this.sort().direction === 'asc' ? 'ascending' : 'descending';
  });
}
