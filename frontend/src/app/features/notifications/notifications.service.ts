import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable, signal } from '@angular/core';
import { map, Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { silentRequest } from '../../core/interceptors/http-context';
import { PageResponse } from '../../shared/models/page-response.model';
import { AppNotification, NotificationPreferences, ReadAllResponse, UnreadCountResponse } from './notification.models';

const URL = `${environment.apiUrl}/notifications`;

/**
 * notification-service /api/notifications. Okunmamış sayısı burada bir signal olarak tutulur: zil rozeti ve
 * bildirimler sayfası (6.13) aynı değeri görür; okundu işaretleme sayıyı sunucuya tekrar sormadan günceller.
 */
@Injectable({ providedIn: 'root' })
export class NotificationsService {
  private readonly http = inject(HttpClient);

  private readonly unread = signal(0);
  readonly unreadCount = this.unread.asReadonly();

  /**
   * Sunucudan gelen okunmamış sayısı bir öncekinden büyük çıktıkça 1 artan sayaç: "başkası bir şey yaptı" ipucu
   * (bkz. RemoteChangesService). Yalnızca yoklama yanıtında hesaplanır; okundu işaretleme/silme sayıyı yerelde
   * düşürür, onlar artış sayılmaz. İlk yanıt (açılıştaki 0 → N) taban değerdir, artış sayılmaz.
   */
  private readonly increases = signal(0);
  readonly unreadIncreases = this.increases.asReadonly();
  /** İlk sunucu yanıtı geldi mi? Gelmeden önceki 0 "bilinmiyor" demektir. */
  private synced = false;

  /** params: isRead, type, page, size. En yeni önce gelir. */
  list(params: HttpParams, options: { silent?: boolean } = {}): Observable<PageResponse<AppNotification>> {
    return this.http.get<PageResponse<AppNotification>>(URL, {
      params,
      context: options.silent ? silentRequest() : undefined,
    });
  }

  /** Zil menüsü için son N bildirim (sessiz: yükleme çubuğu ve hata toast'ı yok). */
  latest(size = 5): Observable<AppNotification[]> {
    return this.list(new HttpParams().set('page', 0).set('size', size), { silent: true }).pipe(map((p) => p.content));
  }

  /** 30 sn'lik yoklama: sessiz istek; sonuç signal'e yazılır (backend Redis'ten döner). */
  refreshUnreadCount(): Observable<number> {
    return this.http.get<UnreadCountResponse>(`${URL}/unread-count`, { context: silentRequest() }).pipe(
      map((r) => r.count),
      tap((count) => {
        if (this.synced && count > this.unread()) {
          this.increases.update((n) => n + 1);
        }
        this.synced = true;
        this.unread.set(count);
      }),
    );
  }

  /** Okunmamış bir bildirim okundu yapılınca rozet bir azalır (sunucu zaten okunmuşsa değiştirmez). */
  markRead(notification: AppNotification): Observable<AppNotification> {
    return this.http.patch<AppNotification>(`${URL}/${notification.id}/read`, null, { context: silentRequest() }).pipe(
      tap(() => {
        if (!notification.isRead) this.unread.update((c) => Math.max(0, c - 1));
      }),
    );
  }

  markAllRead(): Observable<ReadAllResponse> {
    return this.http.patch<ReadAllResponse>(`${URL}/read-all`, null).pipe(tap(() => this.unread.set(0)));
  }

  /** Hiç kaydedilmemişse backend varsayılanları (hepsi açık) döner. */
  getPreferences(): Observable<NotificationPreferences> {
    return this.http.get<NotificationPreferences>(`${URL}/preferences`);
  }

  /** PUT tam değiştirmedir: altı alanın hepsi gönderilir. */
  updatePreferences(preferences: NotificationPreferences): Observable<NotificationPreferences> {
    return this.http.put<NotificationPreferences>(`${URL}/preferences`, preferences);
  }

  delete(notification: AppNotification): Observable<void> {
    return this.http.delete<void>(`${URL}/${notification.id}`).pipe(
      tap(() => {
        if (!notification.isRead) this.unread.update((c) => Math.max(0, c - 1));
      }),
    );
  }
}
