import { inject, Injectable, Signal } from '@angular/core';
import { NotificationsService } from '../../features/notifications/notifications.service';

/**
 * "Sunucuda, başka biri tarafından, benim ekranımı ilgilendiren bir şey değişmiş olabilir" sinyali. Ekranlar
 * (ör. grup detayı) bunu izleyip kendini tazeler; böylece F5 gerekmez.
 *
 * Kaynak şimdilik bildirimler: backend, başkasının yaptığı grup işlemlerinde (harcama, ödeme bildirimi/onayı,
 * üye katıldı/ayrıldı) bana uygulama içi bildirim üretir; zil 30 sn'de bir okunmamış sayısını yoklar. Sayı
 * artınca {@link version} bir artar. Ekranlar bildirim servisini değil bu servisi bilir: ileride WebSocket/SSE
 * gelirse yalnızca burası değişir.
 *
 * Sınır: kullanıcı bir bildirim türünü ayarlardan kapattıysa o olay bildirim üretmez, dolayısıyla tetiklemez;
 * ekran bir sonraki tetiklemede ya da kullanıcının kendi işleminde tazelenir.
 */
@Injectable({ providedIn: 'root' })
export class RemoteChangesService {
  /** Her artış bir uzaktan değişiklik turu; değerin kendisi anlamsızdır, yalnızca değişmesi önemlidir. */
  readonly version: Signal<number> = inject(NotificationsService).unreadIncreases;
}
