import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest } from '../../core/interceptors/http-context';
import { Transaction, TransactionListResponse, TransactionRequest, TransactionType } from './transaction.models';

const URL = `${environment.apiUrl}/transactions`;

/** budget-service /api/transactions. Sahiplik backend'de: başkasının kaydı 404 döner. */
@Injectable({ providedIn: 'root' })
export class TransactionsService {
  private readonly http = inject(HttpClient);

  /** Filtre/sayfa/sıralama ListQuery.toHttpParams'tan gelir; tip ekran tarafından sabitlenir. */
  list(type: TransactionType, params: HttpParams): Observable<TransactionListResponse> {
    return this.http.get<TransactionListResponse>(URL, { params: params.set('type', type) });
  }

  /** Form istekleri: hata toast yerine formda gösterilir (formRequest). */
  create(request: TransactionRequest): Observable<Transaction> {
    return this.http.post<Transaction>(URL, request, { context: formRequest() });
  }

  update(id: number, request: TransactionRequest): Observable<Transaction> {
    return this.http.put<Transaction>(`${URL}/${id}`, request, { context: formRequest() });
  }

  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${URL}/${id}`);
  }
}
