import { Injectable, signal } from '@angular/core';

export interface ConfirmOptions {
  title: string;
  message: string;
  confirmText?: string;
  cancelText?: string;
  /** Silme gibi geri alınamaz işlemler için kırmızı buton. */
  danger?: boolean;
}

interface PendingConfirm extends ConfirmOptions {
  resolve: (result: boolean) => void;
}

/**
 * Onay penceresi. Kullanım:
 *   if (await this.confirm.ask({ title: 'Sil', message: 'Emin misiniz?', danger: true })) { ... }
 * Pencereyi uygulama kökündeki ConfirmModal bileşeni çizer.
 */
@Injectable({ providedIn: 'root' })
export class ConfirmService {
  private readonly _current = signal<PendingConfirm | null>(null);
  readonly current = this._current.asReadonly();

  ask(options: ConfirmOptions): Promise<boolean> {
    // Açık bir pencere varsa onu "iptal" sayıp yenisini aç
    this._current()?.resolve(false);
    return new Promise<boolean>((resolve) => this._current.set({ ...options, resolve }));
  }

  close(result: boolean): void {
    const current = this._current();
    if (current) {
      this._current.set(null);
      current.resolve(result);
    }
  }
}
