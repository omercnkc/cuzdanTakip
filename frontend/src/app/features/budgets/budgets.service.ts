import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest } from '../../core/interceptors/http-context';
import { Budget, BudgetCopyResponse, BudgetCreateRequest, BudgetStatus, BudgetUpdateRequest } from './budget.models';

const URL = `${environment.apiUrl}/budgets`;

/** budget-service /api/budgets. Ay "2026-12" biçiminde. */
@Injectable({ providedIn: 'root' })
export class BudgetsService {
  private readonly http = inject(HttpClient);

  /** Önce toplam bütçe (category null), sonra kategori adına göre; harcanan/kalan/yüzde/seviye ile. */
  status(period: string): Observable<BudgetStatus[]> {
    return this.http.get<BudgetStatus[]>(`${URL}/status`, { params: { period } });
  }

  /** Aynı ay ve kategori için ikinci bütçe 409 BUDGET_ALREADY_EXISTS. */
  create(request: BudgetCreateRequest): Observable<Budget> {
    return this.http.post<Budget>(URL, request, { context: formRequest() });
  }

  /** Yalnızca limit ve uyarı eşiği değişir. */
  update(id: number, request: BudgetUpdateRequest): Observable<Budget> {
    return this.http.put<Budget>(`${URL}/${id}`, request, { context: formRequest() });
  }

  delete(id: number): Observable<void> {
    return this.http.delete<void>(`${URL}/${id}`);
  }

  /** from ayının bütçelerini to ayına kopyalar; hedefte olanlar atlanır (tekrar çalıştırmak güvenli). */
  copy(from: string, to: string): Observable<BudgetCopyResponse> {
    return this.http.post<BudgetCopyResponse>(`${URL}/copy`, null, { params: new HttpParams().set('from', from).set('to', to) });
  }
}
