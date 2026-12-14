import { Component, inject, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { ToastService } from '../../../core/services/toast.service';
import { NotificationPreferences, PREFERENCE_OPTIONS, PreferenceKey } from '../notification.models';
import { NotificationsService } from '../notifications.service';

/**
 * Bildirim tercihleri kartı (6.14, Profil sayfasında). Her düğme değiştiği anda kaydedilir (ayrı "Kaydet" yok):
 * ekran hemen güncellenir (iyimser güncelleme), istek başarısız olursa eski değere döner. PUT tam değiştirme olduğu
 * için altı alanın hepsi gönderilir; bir kayıt sürerken düğmeler kilitlenir ki iki PUT birbirinin değerini ezmesin.
 */
@Component({
  selector: 'app-notification-preferences',
  template: `
    <div class="card">
      <div class="card-body">
        <h2 class="h6 mb-1">Bildirim tercihleri</h2>
        <p class="text-body-secondary small mb-3">
          Hangi bildirimleri almak istediğini seç; değişiklik hemen kaydedilir. Sistem duyuruları ve aylık özet her zaman gelir.
        </p>

        @if (prefs(); as current) {
          <div class="row g-3" [attr.aria-busy]="saving()">
            @for (option of options; track option.key) {
              <div class="col-md-6">
                <div class="form-check form-switch">
                  <input class="form-check-input" type="checkbox" role="switch" [id]="'pref-' + option.key"
                         [attr.aria-describedby]="'pref-' + option.key + '-help'"
                         [checked]="current[option.key]" [disabled]="saving()" (change)="toggle(option.key)" />
                  <label class="form-check-label" [for]="'pref-' + option.key">{{ option.label }}</label>
                  <div class="form-text mt-0" [id]="'pref-' + option.key + '-help'">{{ option.description }}</div>
                </div>
              </div>
            }
          </div>
        } @else if (resource.status() === 'error') {
          <div class="alert alert-danger small py-2 d-flex align-items-center gap-2 mb-0" role="alert">
            <span class="me-auto">Bildirim tercihleri yüklenemedi.</span>
            <button type="button" class="btn btn-sm btn-outline-danger" (click)="resource.reload()">Tekrar dene</button>
          </div>
        } @else {
          <div class="placeholder-glow" aria-busy="true" aria-label="Yükleniyor">
            @for (option of options; track option.key) {
              <span class="placeholder col-5 rounded d-block mb-3"></span>
            }
          </div>
        }
      </div>
    </div>
  `,
})
export class NotificationPreferencesCard {
  private readonly notifications = inject(NotificationsService);
  private readonly toast = inject(ToastService);

  protected readonly options = PREFERENCE_OPTIONS;
  protected readonly resource = rxResource({ stream: () => this.notifications.getPreferences() });
  /**
   * Ekrandaki değerler. linkedSignal: resource'tan türetilir (yükleme / tekrar dene sonrası kendini yeniler) ama
   * computed'dan farklı olarak elle de yazılabilir: iyimser güncelleme ve hata sonrası geri alma bununla yapılır.
   */
  protected readonly prefs = linkedSignal<NotificationPreferences | null>(() =>
    this.resource.hasValue() ? this.resource.value() : null,
  );
  protected readonly saving = signal(false);

  protected toggle(key: PreferenceKey): void {
    const previous = this.prefs();
    if (!previous || this.saving()) return;
    const next = { ...previous, [key]: !previous[key] };
    this.prefs.set(next);
    this.saving.set(true);
    this.notifications.updatePreferences(next).subscribe({
      next: (saved) => {
        this.prefs.set(saved);
        this.saving.set(false);
        const option = this.options.find((o) => o.key === key)!;
        this.toast.success(`${option.label} ${saved[key] ? 'açıldı' : 'kapatıldı'}`);
      },
      // Hata toast'ını ErrorInterceptor gösterir; düğme eski konumuna döner
      error: () => {
        this.prefs.set(previous);
        this.saving.set(false);
      },
    });
  }
}
