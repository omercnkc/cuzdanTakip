import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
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
}
