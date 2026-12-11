import { Component, computed, input, model } from '@angular/core';
import { formatPeriod, shiftPeriod } from '../../date/month';

/**
 * Ay seçici: önceki / sonraki ay okları, ortada ay adı, başka bir aydayken "Bu ay" kısayolu.
 * type="month" kullanılmadı: Firefox ve masaüstü Safari desteklemiyor.
 *   <app-month-picker [(value)]="period" [current]="thisMonth" />
 */
@Component({
  selector: 'app-month-picker',
  template: `
    <div class="d-inline-flex align-items-center gap-1">
      <div class="btn-group" role="group" aria-label="Ay seçimi">
        <button type="button" class="btn btn-outline-secondary" aria-label="Önceki ay" (click)="shift(-1)">
          <i class="bi bi-chevron-left" aria-hidden="true"></i>
        </button>
        <span class="btn btn-outline-secondary disabled text-body fw-medium month-label" aria-live="polite"
              data-testid="month-label">{{ label() }}</span>
        <button type="button" class="btn btn-outline-secondary" aria-label="Sonraki ay" (click)="shift(1)">
          <i class="bi bi-chevron-right" aria-hidden="true"></i>
        </button>
      </div>
      @if (current() && value() !== current()) {
        <button type="button" class="btn btn-link btn-sm" (click)="value.set(current()!)">Bu ay</button>
      }
    </div>
  `,
  styles: `.month-label { min-width: 9rem; opacity: 1; }`,
})
export class MonthPicker {
  /** "2026-12" */
  readonly value = model.required<string>();
  /** İçinde bulunulan ay; verilirse ondan uzaklaşınca "Bu ay" kısayolu çıkar. */
  readonly current = input<string | null>(null);

  protected readonly label = computed(() => formatPeriod(this.value()));

  protected shift(months: number): void {
    this.value.set(shiftPeriod(this.value(), months));
  }
}
