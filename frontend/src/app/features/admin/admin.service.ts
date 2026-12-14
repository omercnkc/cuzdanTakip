import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { environment } from '../../../environments/environment';
import { Role, UserStatus } from '../../core/auth/auth.models';
import { formRequest } from '../../core/interceptors/http-context';
import { PageResponse } from '../../shared/models/page-response.model';
import { CategoryCreateRequest, CategoryDeleteResponse, CategoryUpdateRequest } from '../categories/categories.service';
import { TransactionType } from '../transactions/transaction.models';
import {
  AdminCategory,
  AdminDashboard,
  AdminUser,
  Announcement,
  AnnouncementRequest,
  MonthlyCount,
} from './admin.models';

const ADMIN = `${environment.apiUrl}/admin`;

/**
 * Yönetim paneli uçları. Yetki üç katmanda kontrol edilir (gateway admin-paths, servis güvenlik zinciri,
 * @PreAuthorize); buradaki ekranlar yalnızca adminGuard'ın arkasında açılır.
 *
 * Durum/rol değişikliğinde kural ihlalleri (kendini engelleme, son admin, kapalı hesap) 409/422 döner;
 * ErrorInterceptor backend'in Türkçe mesajını toast olarak gösterir.
 */
@Injectable({ providedIn: 'root' })
export class AdminService {
  private readonly http = inject(HttpClient);

  dashboard(): Observable<AdminDashboard> {
    return this.http.get<AdminDashboard>(`${ADMIN}/dashboard`);
  }

  /** Son `months` ayın kayıt sayıları (eskiden yeniye, kayıt olmayan aylar 0). */
  registrations(months = 12): Observable<MonthlyCount[]> {
    return this.http.get<MonthlyCount[]>(`${ADMIN}/users/registrations`, { params: { months } });
  }

  users(params: HttpParams): Observable<PageResponse<AdminUser>> {
    return this.http.get<PageResponse<AdminUser>>(`${ADMIN}/users`, { params });
  }

  changeStatus(id: number, status: Extract<UserStatus, 'ACTIVE' | 'BANNED'>): Observable<AdminUser> {
    return this.http.patch<AdminUser>(`${ADMIN}/users/${id}/status`, { status });
  }

  changeRole(id: number, role: Role): Observable<AdminUser> {
    return this.http.patch<AdminUser>(`${ADMIN}/users/${id}/role`, { role });
  }

  announcements(params: HttpParams): Observable<PageResponse<Announcement>> {
    return this.http.get<PageResponse<Announcement>>(`${ADMIN}/announcements`, { params });
  }

  /** Doğrulama hataları formda gösterilir (formRequest: otomatik toast yok). */
  createAnnouncement(request: AnnouncementRequest): Observable<Announcement> {
    return this.http.post<Announcement>(`${ADMIN}/announcements`, request, { context: formRequest() });
  }

  /** Pasifler dahil tüm sistem kategorileri. */
  categories(type?: TransactionType): Observable<AdminCategory[]> {
    return this.http.get<AdminCategory[]>(`${ADMIN}/categories`, { params: type ? { type } : {} });
  }

  createCategory(request: CategoryCreateRequest): Observable<AdminCategory> {
    return this.http.post<AdminCategory>(`${ADMIN}/categories`, request, { context: formRequest() });
  }

  updateCategory(id: number, request: CategoryUpdateRequest): Observable<AdminCategory> {
    return this.http.put<AdminCategory>(`${ADMIN}/categories/${id}`, request, { context: formRequest() });
  }

  /** Kullanımdaysa pasifleştirilir (DEACTIVATED); kod tarafından kullanılan kategori 409 SYSTEM_CATEGORY_PROTECTED. */
  deleteCategory(id: number): Observable<CategoryDeleteResponse> {
    return this.http.delete<CategoryDeleteResponse>(`${ADMIN}/categories/${id}`);
  }
}
