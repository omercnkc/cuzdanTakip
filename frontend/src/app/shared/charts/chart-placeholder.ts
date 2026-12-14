import { Component, input, output } from '@angular/core';
import { EmptyState } from '../components/empty-state/empty-state';
import { ChartStatus } from './chart.models';

/**
 * Grafik yerine gösterilen alan: yükleniyorken iskelet (Bootstrap placeholder), istek hata verdiyse
 * "Tekrar dene" düğmeli hata kutusu, veri yokken boş durum.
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
    } @else if (status() === 'error') {
      <div class="d-flex flex-column align-items-center justify-content-center text-center gap-2"
           [style.min-height.px]="height()" role="alert">
        <i class="bi bi-exclamation-triangle fs-3 text-danger" aria-hidden="true"></i>
        <div class="fw-semibold">Grafik yüklenemedi</div>
        <button type="button" class="btn btn-sm btn-outline-danger" (click)="retry.emit()">Tekrar dene</button>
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
  /** Hata kutusundaki "Tekrar dene"; grafik bileşeni bunu kendi (retry) çıkışına aktarır. */
  readonly retry = output<void>();
}
