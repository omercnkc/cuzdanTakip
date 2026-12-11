import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest } from '../../core/interceptors/http-context';
import { Subscription, SubscriptionListResponse, SubscriptionRequest, SubscriptionStatus } from './subscription.models';

const URL = `${environment.apiUrl}/subscriptions`;

/** budget-service /api/subscriptions. Liste sayfalanmaz (kişi başı birkaç düzine kayıt, plan §15). */
@Injectable({ providedIn: 'root' })
export class SubscriptionsService {
  private readonly http = inject(HttpClient);

  /** Tüm durumlar tek istekte: sekme ve arama bellekte süzülür. Toplamlar her zaman aktiflerindir. */
  list(): Observable<SubscriptionListResponse> {
    return this.http.get<SubscriptionListResponse>(URL);
  }

  create(request: SubscriptionRequest): Observable<Subscription> {
    return this.http.post<Subscription>(URL, request, { context: formRequest() });
  }

  /** İptal edilmiş abonelik güncellenemez (409). Periyot/başlangıç değişirse sonraki ödeme yeniden hesaplanır. */
  update(id: number, request: SubscriptionRequest): Observable<Subscription> {
    return this.http.put<Subscription>(`${URL}/${id}`, request, { context: formRequest() });
  }

  /** ACTIVE ⇄ PAUSED, ikisinden CANCELLED. Bitişi geçmiş aboneliği devam ettirmek 422 (hata toast'ı). */
  changeStatus(id: number, status: SubscriptionStatus): Observable<Subscription> {
    return this.http.patch<Subscription>(`${URL}/${id}/status`, { status });
  }

  /** Oluşmuş giderler kalır. */
  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${URL}/${id}`);
  }
}
