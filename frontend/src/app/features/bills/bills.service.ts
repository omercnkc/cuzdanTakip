import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest, silentRequest } from '../../core/interceptors/http-context';
import { PageResponse } from '../../shared/models/page-response.model';
import { Bill, BillPayRequest, BillPayResponse, BillRequest, BillStatus } from './bill.models';

const URL = `${environment.apiUrl}/bills`;

/** budget-service /api/bills. Faturalar her ay birikir: liste backend'de sayfalanır ve durumla süzülür (plan §15). */
@Injectable({ providedIn: 'root' })
export class BillsService {
  private readonly http = inject(HttpClient);

  /** params: status, startDate, endDate (son ödeme tarihi), page, size, sort. */
  list(params: HttpParams): Observable<PageResponse<Bill>> {
    return this.http.get<PageResponse<Bill>>(URL, { params });
  }

  /** Sekme rozeti için yalnızca sayı (size=1). Sessiz: hata toast'ı ve yükleme çubuğu yok. */
  count(status: BillStatus): Observable<number> {
    const params = new HttpParams().set('status', status).set('size', 1);
    return this.http
      .get<PageResponse<Bill>>(URL, { params, context: silentRequest() })
      .pipe(map((page) => page.totalElements));
  }

  create(request: BillRequest): Observable<Bill> {
    return this.http.post<Bill>(URL, request, { context: formRequest() });
  }

  /** Ödenmiş fatura güncellenemez (409 BILL_ALREADY_PAID). */
  update(id: number, request: BillRequest): Observable<Bill> {
    return this.http.put<Bill>(`${URL}/${id}`, request, { context: formRequest() });
  }

  /** Gider kaydı oluşur; MONTHLY ise sonraki ayın faturası açılır (nextBill). */
  pay(id: number, request: BillPayRequest): Observable<BillPayResponse> {
    return this.http.post<BillPayResponse>(`${URL}/${id}/pay`, request, { context: formRequest() });
  }

  /** Ödemeyle oluşmuş gider kaydı kalır. */
  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${URL}/${id}`);
  }
}
