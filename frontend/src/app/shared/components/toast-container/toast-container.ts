import { Component, inject } from '@angular/core';
import { ToastService, ToastType } from '../../../core/services/toast.service';

const ICONS: Record<ToastType, string> = {
  success: 'bi-check-circle-fill text-success',
  error: 'bi-x-circle-fill text-danger',
  warning: 'bi-exclamation-triangle-fill text-warning',
  info: 'bi-info-circle-fill text-info',
};

/** ToastService'teki mesajları sağ altta listeler. Uygulama kökünde bir kez bulunur. */
@Component({
  selector: 'app-toast-container',
  template: `
    <div class="toast-container position-fixed bottom-0 end-0 p-3" aria-live="polite" aria-atomic="true">
      @for (toast of toastService.toasts(); track toast.id) {
        <div class="toast show align-items-center border-0 shadow" role="alert">
          <div class="d-flex align-items-start gap-2 p-3">
            <i class="bi fs-5 {{ icons[toast.type] }}" aria-hidden="true"></i>
            <div class="flex-grow-1">
              <div>{{ toast.message }}</div>
              @if (toast.detail) {
                <small class="text-body-secondary">{{ toast.detail }}</small>
              }
            </div>
            <button type="button" class="btn-close" aria-label="Kapat" (click)="toastService.dismiss(toast.id)"></button>
          </div>
        </div>
      }
    </div>
  `,
  styles: `.toast-container { z-index: 1090; }`,
})
export class ToastContainer {
  protected readonly toastService = inject(ToastService);
  protected readonly icons = ICONS;
}
