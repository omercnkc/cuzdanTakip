import { DecimalPipe } from '@angular/common';
import { Component, computed, input, output } from '@angular/core';
import { PAGE_SIZE_OPTIONS } from '../../list-query/list-query';

/** Sayfa düğmeleri arasındaki boşluk ("…"). */
export const GAP = -1;

/**
 * Gösterilecek sayfa numaraları (0 tabanlı): ilk, son, mevcut ve iki yanı; aradakiler GAP ile kısaltılır.
 * Örnek (10 sayfa, mevcut 5): [0, GAP, 4, 5, 6, GAP, 9]
 */
export function visiblePages(current: number, total: number): number[] {
  if (total <= 7) {
    return Array.from({ length: total }, (_, i) => i);
  }
  const pages = new Set([0, total - 1, current - 1, current, current + 1].filter((p) => p >= 0 && p < total));
  // Baştaki/sondaki tek sayfalık boşluk "…" yerine sayfanın kendisiyle doldurulur
  if (current <= 3) [1, 2, 3, 4].forEach((p) => pages.add(p));
  if (current >= total - 4) [total - 5, total - 4, total - 3, total - 2].forEach((p) => pages.add(p));
  const sorted = [...pages].sort((a, b) => a - b);
  return sorted.flatMap((page, i) => (i > 0 && page - sorted[i - 1] > 1 ? [GAP, page] : [page]));
}

/**
 * Sayfalama çubuğu: "21–40 / 137 kayıt", sayfa düğmeleri ve sayfa boyutu seçimi.
 * Sayfa numaraları 0 tabanlıdır (backend ile aynı), ekranda 1 tabanlı gösterilir.
 */
@Component({
  selector: 'app-paginator',
  imports: [DecimalPipe],
  template: `
    <div class="d-flex flex-wrap align-items-center justify-content-between gap-2">
      <div class="d-flex align-items-center gap-2 small text-body-secondary">
        <span>
          @if (totalElements() > 0) {
            {{ from() | number }}–{{ to() | number }} / {{ totalElements() | number }} kayıt
          } @else {
            0 kayıt
          }
        </span>
        <select class="form-select form-select-sm w-auto" aria-label="Sayfa başına kayıt"
                [value]="size()" (change)="onSize($event)">
          @for (option of sizeOptions(); track option) {
            <option [value]="option" [selected]="option === size()">{{ option }} / sayfa</option>
          }
        </select>
      </div>

      @if (totalPages() > 1) {
        <nav aria-label="Sayfalar">
          <ul class="pagination pagination-sm mb-0">
            <li class="page-item" [class.disabled]="page() === 0">
              <button type="button" class="page-link" aria-label="Önceki sayfa" [disabled]="page() === 0"
                      (click)="go(page() - 1)"><i class="bi bi-chevron-left" aria-hidden="true"></i></button>
            </li>
            @for (p of pages(); track $index) {
              @if (p === gap) {
                <li class="page-item disabled"><span class="page-link">…</span></li>
              } @else {
                <li class="page-item" [class.active]="p === page()">
                  <button type="button" class="page-link" [attr.aria-current]="p === page() ? 'page' : null"
                          (click)="go(p)">{{ p + 1 }}</button>
                </li>
              }
            }
            <li class="page-item" [class.disabled]="page() >= totalPages() - 1">
              <button type="button" class="page-link" aria-label="Sonraki sayfa"
                      [disabled]="page() >= totalPages() - 1" (click)="go(page() + 1)">
                <i class="bi bi-chevron-right" aria-hidden="true"></i></button>
            </li>
          </ul>
        </nav>
      }
    </div>
  `,
})
export class Paginator {
  readonly page = input.required<number>();
  readonly size = input.required<number>();
  readonly totalElements = input.required<number>();
  readonly totalPages = input.required<number>();
  readonly sizeOptions = input<readonly number[]>(PAGE_SIZE_OPTIONS);

  readonly pageChange = output<number>();
  readonly sizeChange = output<number>();

  protected readonly gap = GAP;
  protected readonly pages = computed(() => visiblePages(this.page(), this.totalPages()));
  protected readonly from = computed(() => this.page() * this.size() + 1);
  protected readonly to = computed(() => Math.min((this.page() + 1) * this.size(), this.totalElements()));

  protected go(page: number): void {
    if (page !== this.page() && page >= 0 && page < this.totalPages()) {
      this.pageChange.emit(page);
    }
  }

  protected onSize(event: Event): void {
    this.sizeChange.emit(Number((event.target as HTMLSelectElement).value));
  }
}
