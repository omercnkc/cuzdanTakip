import { Component, computed, input } from '@angular/core';
import { barWidth, BudgetStatus, LEVEL_TONES } from '../budget.models';

/**
 * Bütçe ilerleme çubuğu: genişlik harcanan yüzdesi (0–100'e kırpılır), renk backend'in seviyesi (yeşil / sarı /
 * kırmızı). Uyarı eşiği ince bir çizgiyle işaretlenir. Dashboard'daki bütçe çubukları da bunu kullanır (4.7).
 */
@Component({
  selector: 'app-budget-bar',
  template: `
    <div class="progress" role="progressbar" [attr.aria-valuenow]="budget().percent" aria-valuemin="0"
         aria-valuemax="100" [attr.aria-label]="label()">
      <div class="progress-bar" [class]="'progress-bar bg-' + tone()" [style.width.%]="width()"></div>
    </div>
    @if (budget().alertThreshold < 100) {
      <div class="threshold-mark" [style.left.%]="budget().alertThreshold"
           [title]="'Uyarı eşiği %' + budget().alertThreshold"></div>
    }
  `,
  styles: `
    :host { display: block; position: relative; }
    .progress { height: .75rem; }
    :host(.large) .progress { height: 1.25rem; }
    .threshold-mark { position: absolute; top: -3px; bottom: -3px; width: 2px; background: var(--bs-body-color);
      opacity: .35; transform: translateX(-1px); }
  `,
})
export class BudgetBar {
  readonly budget = input.required<BudgetStatus>();

  protected readonly tone = computed(() => LEVEL_TONES[this.budget().level]);
  protected readonly width = computed(() => barWidth(this.budget().percent));
  protected readonly label = computed(() => `${this.budget().category?.name ?? 'Toplam bütçe'} kullanımı`);
}
