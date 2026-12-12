import { Component, input } from '@angular/core';
import { EmptyState } from '../components/empty-state/empty-state';
import { ChartStatus } from './chart.models';

/**
 * Grafik yerine gösterilen alan: yükleniyorken iskelet (Bootstrap placeholder), veri yokken boş durum.
 * Grafikle aynı yüksekliği tutar; veri gelince sayfa zıplamaz.
 */
@Component({
  selector: 'app-chart-placeholder',
  imports: [EmptyState],
  template: `
    @if (status() === 'loading') {
      <div class="placeholder-glow" [style.height.px]="height()" role="status" aria-live="polite">
        <span class="placeholder w-100 h-100 rounded-3"></span>
        <span class="visually-hidden">Grafik yükleniyor…</span>
      </div>
    } @else {
      <div class="d-flex align-items-center justify-content-center" [style.min-height.px]="height()">
        <app-empty-state icon="bi-bar-chart" [title]="emptyTitle()" [description]="emptyDescription()" />
      </div>
    }
  `,
})
export class ChartPlaceholder {
  readonly status = input.required<Exclude<ChartStatus, 'ready'>>();
  readonly height = input.required<number>();
  readonly emptyTitle = input('Bu dönemde veri yok');
  readonly emptyDescription = input<string>();
}
