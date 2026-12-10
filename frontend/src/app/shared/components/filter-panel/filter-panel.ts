import { Component, input, output, signal } from '@angular/core';

/**
 * Filtre paneli kabı (plan §15): başlıkta aktif filtre sayısı rozeti ve "Temizle" butonu.
 * Mobilde varsayılan olarak kapalıdır (başlığa dokununca açılır), md ve üstünde her zaman açıktır.
 *
 *   <app-filter-panel [activeCount]="query.activeFilterCount()" (clear)="query.clear()">
 *     …form alanları…
 *   </app-filter-panel>
 */
@Component({
  selector: 'app-filter-panel',
  template: `
    <div class="card mb-3">
      <div class="card-header d-flex align-items-center gap-2 py-2">
        <button type="button" class="btn btn-link p-0 text-body text-decoration-none fw-semibold d-flex align-items-center gap-2"
                [attr.aria-expanded]="open()" aria-controls="filter-panel-body" (click)="open.set(!open())">
          <i class="bi bi-funnel" aria-hidden="true"></i>
          {{ title() }}
          @if (activeCount() > 0) {
            <span class="badge rounded-pill text-bg-primary" [attr.aria-label]="activeCount() + ' aktif filtre'">
              {{ activeCount() }}
            </span>
          }
          <i class="bi d-md-none" [class.bi-chevron-down]="!open()" [class.bi-chevron-up]="open()" aria-hidden="true"></i>
        </button>
        <button type="button" class="btn btn-sm btn-outline-secondary ms-auto" [disabled]="activeCount() === 0"
                (click)="clear.emit()">
          <i class="bi bi-x-lg me-1" aria-hidden="true"></i>Temizle
        </button>
      </div>
      <div id="filter-panel-body" class="card-body d-md-block" [class.d-none]="!open()">
        <ng-content />
      </div>
    </div>
  `,
})
export class FilterPanel {
  readonly title = input('Filtreler');
  readonly activeCount = input(0);
  readonly clear = output<void>();

  protected readonly open = signal(false);
}
