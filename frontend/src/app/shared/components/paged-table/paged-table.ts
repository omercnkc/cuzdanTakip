import { Component, computed, input, output } from '@angular/core';
import { PageResponse } from '../../models/page-response.model';
import { PAGE_SIZE_OPTIONS } from '../../list-query/list-query';
import { EmptyState } from '../empty-state/empty-state';
import { Paginator } from '../paginator/paginator';

/**
 * Sayfalı tablo kabı: tabloyu (içerik olarak verilir) kart içinde gösterir, altına sayfalama ekler.
 * - İlk yüklemede iskelet satırlar (skeleton)
 * - Yeni sayfa/filtre yüklenirken eski veri soluk kalır (tablo zıplamaz)
 * - Sonuç yoksa boş durum; [empty] ile işaretlenen içerik (ör. "Ekle" butonu) onun içine konur
 *
 *   <app-paged-table [page]="page()" [loading]="loading()" (pageChange)="query.setPage($event)"
 *                    (sizeChange)="query.setSize($event)" emptyTitle="Kayıt bulunamadı">
 *     <table class="table">…</table>
 *   </app-paged-table>
 */
@Component({
  selector: 'app-paged-table',
  imports: [EmptyState, Paginator],
  template: `
    <div class="card">
      @if (!page() && loading()) {
        <div class="card-body" aria-busy="true" aria-label="Yükleniyor">
          @for (row of skeletonRows; track row) {
            <div class="placeholder-glow d-flex gap-3 py-2">
              <span class="placeholder col-2 rounded"></span>
              <span class="placeholder col-4 rounded"></span>
              <span class="placeholder col-3 rounded"></span>
              <span class="placeholder col-2 rounded ms-auto"></span>
            </div>
          }
        </div>
      } @else if (isEmpty()) {
        <app-empty-state [icon]="emptyIcon()" [title]="emptyTitle()" [description]="emptyDescription()">
          <ng-content select="[empty]" />
        </app-empty-state>
      } @else if (page(); as p) {
        <div class="table-responsive table-wrapper" [class.is-loading]="loading()" [attr.aria-busy]="loading()">
          <ng-content />
        </div>
        <div class="card-footer bg-transparent">
          <app-paginator [page]="p.page" [size]="p.size" [totalElements]="p.totalElements"
                         [totalPages]="p.totalPages" [sizeOptions]="sizeOptions()"
                         (pageChange)="pageChange.emit($event)" (sizeChange)="sizeChange.emit($event)" />
        </div>
      }
    </div>
  `,
  styles: `
    .table-wrapper { transition: opacity .15s; }
    .table-wrapper.is-loading { opacity: .55; pointer-events: none; }
    :host ::ng-deep .table-wrapper > .table { margin-bottom: 0; }
  `,
})
export class PagedTable {
  readonly page = input<PageResponse<unknown> | null>(null);
  readonly loading = input(false);
  readonly sizeOptions = input<readonly number[]>(PAGE_SIZE_OPTIONS);
  readonly emptyIcon = input('bi-inbox');
  readonly emptyTitle = input('Kayıt bulunamadı');
  readonly emptyDescription = input<string>();

  readonly pageChange = output<number>();
  readonly sizeChange = output<number>();

  protected readonly skeletonRows = [1, 2, 3, 4, 5];
  protected readonly isEmpty = computed(() => this.page()?.totalElements === 0);
}
