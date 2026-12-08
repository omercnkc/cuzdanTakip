import { Injectable, signal } from '@angular/core';

export type ToastType = 'success' | 'error' | 'warning' | 'info';

export interface Toast {
  id: number;
  type: ToastType;
  message: string;
  /** Küçük yazıyla gösterilen ek bilgi (ör. destek kodu). */
  detail?: string;
}

/** Ekranın köşesinde kısa süreli mesajlar. ToastContainer bileşeni bu listeyi çizer. */
@Injectable({ providedIn: 'root' })
export class ToastService {
  private nextId = 1;
  private readonly _toasts = signal<Toast[]>([]);
  readonly toasts = this._toasts.asReadonly();

  success(message: string, detail?: string): void {
    this.show('success', message, detail);
  }

  error(message: string, detail?: string): void {
    this.show('error', message, detail, 7000);
  }

  warning(message: string, detail?: string): void {
    this.show('warning', message, detail);
  }

  info(message: string, detail?: string): void {
    this.show('info', message, detail);
  }

  dismiss(id: number): void {
    this._toasts.update((list) => list.filter((t) => t.id !== id));
  }

  private show(type: ToastType, message: string, detail?: string, durationMs = 4000): void {
    const id = this.nextId++;
    // Aynı anda en fazla 4 toast: en eskisi düşer
    this._toasts.update((list) => [...list.slice(-3), { id, type, message, detail }]);
    setTimeout(() => this.dismiss(id), durationMs);
  }
}
