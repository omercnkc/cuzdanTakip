import { Component, input, output } from '@angular/core';

/**
 * Liste boşken gösterilen alan. Örnek:
 *   <app-empty-state icon="bi-wallet2" title="Henüz gelir yok"
 *                    description="İlk gelirini ekleyerek başla" actionText="Gelir ekle" (action)="openForm()" />
 */
@Component({
  selector: 'app-empty-state',
  template: `
    <div class="text-center py-5 px-3">
      <div class="empty-icon mx-auto mb-3"><i class="bi {{ icon() }}" aria-hidden="true"></i></div>
      <h3 class="h6 fw-semibold mb-1">{{ title() }}</h3>
      @if (description()) {
        <p class="text-body-secondary small mb-3">{{ description() }}</p>
      }
      @if (actionText()) {
        <button type="button" class="btn btn-primary btn-sm" (click)="action.emit()">
          <i class="bi bi-plus-lg me-1" aria-hidden="true"></i>{{ actionText() }}
        </button>
      }
      <ng-content />
    </div>
  `,
  styles: `
    .empty-icon { width: 64px; height: 64px; border-radius: 50%; display: grid; place-items: center;
      background: rgba(var(--bs-primary-rgb), .08); color: var(--bs-primary); font-size: 1.75rem; }
  `,
})
export class EmptyState {
  readonly icon = input('bi-inbox');
  readonly title = input.required<string>();
  readonly description = input<string>();
  readonly actionText = input<string>();
  readonly action = output<void>();
}
