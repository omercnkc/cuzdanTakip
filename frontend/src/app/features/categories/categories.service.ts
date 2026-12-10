import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { formRequest } from '../../core/interceptors/http-context';
import { Category, TransactionType } from '../transactions/transaction.models';

const URL = `${environment.apiUrl}/categories`;

/**
 * budget-service /api/categories: sistem kategorileri + kullanıcının kendi kategorileri.
 * Backend bu listeyi kullanıcı bazında Redis'te önbelleğe alır; tekrar çağırmak ucuzdur.
 */
@Injectable({ providedIn: 'root' })
export class CategoriesService {
  private readonly http = inject(HttpClient);

  /**
   * @param includeInactive true: silinmiş ama geçmiş kayıtlarda kullanılan kategoriler de gelir
   *                        (filtrede ve eski kaydı düzenlerken gerekir; yeni kayıtta seçilemezler)
   */
  list(type?: TransactionType, includeInactive = false): Observable<Category[]> {
    const params: Record<string, string> = {};
    if (type) params['type'] = type;
    if (includeInactive) params['includeInactive'] = 'true';
    return this.http.get<Category[]>(URL, { params });
  }

  /** Aynı ad kullanıcının kendi PASİF kategorisiyse backend yeni kayıt açmaz, onu yeniden aktifleştirir. */
  create(request: CategoryCreateRequest): Observable<Category> {
    return this.http.post<Category>(URL, request, { context: formRequest() });
  }

  /** Tip değiştirilemez (bağlı işlemlerin tip uyumu bozulurdu); gövdede yok. */
  update(id: number, request: CategoryUpdateRequest): Observable<Category> {
    return this.http.put<Category>(`${URL}/${id}`, request, { context: formRequest() });
  }

  /** İşlemlerde kullanılıyorsa backend silmez, pasifleştirir (result = DEACTIVATED). */
  delete(id: number): Observable<CategoryDeleteResponse> {
    return this.http.delete<CategoryDeleteResponse>(`${URL}/${id}`);
  }
}

export interface CategoryCreateRequest {
  name: string;
  type: TransactionType;
  icon: string;
  color: string;
}

export type CategoryUpdateRequest = Omit<CategoryCreateRequest, 'type'>;

export interface CategoryDeleteResponse {
  id: number;
  result: 'DELETED' | 'DEACTIVATED';
}
