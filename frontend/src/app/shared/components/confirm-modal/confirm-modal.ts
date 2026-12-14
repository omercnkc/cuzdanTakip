import { Component, effect, ElementRef, inject, viewChild } from '@angular/core';
import { ConfirmService } from '../../../core/services/confirm.service';
import { FocusTrap } from '../../a11y/focus-trap';

/**
 * ConfirmService.ask() çağrıldığında açılan onay penceresi. Bootstrap'ın modal görünümü kullanılır
 * ama Bootstrap JS'e ihtiyaç yoktur: açık/kapalı durumu signal'dan gelir.
 * Escape ve arka plana tıklama "vazgeç" sayılır.
 */
@Component({
  imports: [FocusTrap],
  selector: 'app-confirm-modal',
  host: { '(document:keydown.escape)': 'onEscape()' },
  template: `
    @if (confirm.current(); as dialog) {
      <div class="modal-backdrop fade show"></div>
      <div class="modal fade show d-block" tabindex="-1" role="dialog" aria-modal="true" appFocusTrap
           aria-labelledby="confirm-title" (click)="confirm.close(false)">
        <div class="modal-dialog modal-dialog-centered" (click)="$event.stopPropagation()">
          <div class="modal-content">
            <div class="modal-header">
              <h5 class="modal-title" id="confirm-title">{{ dialog.title }}</h5>
              <button type="button" class="btn-close" aria-label="Kapat" (click)="confirm.close(false)"></button>
            </div>
            <div class="modal-body">{{ dialog.message }}</div>
            <div class="modal-footer">
              <button type="button" class="btn btn-outline-secondary" (click)="confirm.close(false)">
                {{ dialog.cancelText ?? 'Vazgeç' }}
              </button>
              <button #confirmButton type="button" class="btn" [class.btn-danger]="dialog.danger"
                      [class.btn-primary]="!dialog.danger" (click)="confirm.close(true)">
                {{ dialog.confirmText ?? 'Onayla' }}
              </button>
            </div>
          </div>
        </div>
      </div>
    }
  `,
})
export class ConfirmModal {
  protected readonly confirm = inject(ConfirmService);
  private readonly confirmButton = viewChild<ElementRef<HTMLButtonElement>>('confirmButton');

  constructor() {
    // Pencere açılınca klavye odağı onay butonuna gelsin
    effect(() => this.confirmButton()?.nativeElement.focus());
  }

  protected onEscape(): void {
    if (this.confirm.current()) {
      this.confirm.close(false);
    }
  }
}
