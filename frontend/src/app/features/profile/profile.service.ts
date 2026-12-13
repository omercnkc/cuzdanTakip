import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { map, Observable, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { LoginResponse, User } from '../../core/auth/auth.models';
import { AuthService } from '../../core/auth/auth.service';
import { formRequest } from '../../core/interceptors/http-context';

const ME_URL = `${environment.apiUrl}/users/me`;

export interface UpdateProfileRequest {
  firstName: string;
  lastName: string;
}

export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}

/** Kullanıcının kendi profili (auth-service /api/users/me). Başarılı işlemler oturum durumuna yansıtılır. */
@Injectable({ providedIn: 'root' })
export class ProfileService {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);

  updateProfile(request: UpdateProfileRequest): Observable<User> {
    return this.http
      .put<User>(ME_URL, request, { context: formRequest() })
      .pipe(tap((user) => this.auth.updateCurrentUser(user)));
  }

  /**
   * Backend diğer tüm oturumları kapatır ve bu cihaz için yeni token çifti döner
   * (refresh çerezi Set-Cookie ile yenilenir; withCredentials bu yüzden gerekli).
   */
  changePassword(request: ChangePasswordRequest): Observable<User> {
    return this.http
      .put<LoginResponse>(`${ME_URL}/password`, request, { withCredentials: true, context: formRequest() })
      .pipe(tap((response) => this.auth.applySession(response)), map((r) => r.user));
  }
  /**
   * Hesabı kapatır (DELETE /api/users/me, 5.14). Backend gruplardaki bakiyeyi group-service'e sorar: 0 değilse
   * 422 GROUP_BALANCE_NOT_ZERO, group-service'e ulaşılamazsa 503 (hesap kapatılmaz). Başarıda tüm oturumlar
   * kapanır ve refresh çerezi silinir (withCredentials); yerel oturum da temizlenir.
   */
  closeAccount(): Observable<void> {
    return this.http
      .delete<void>(ME_URL, { withCredentials: true, context: formRequest() })
      .pipe(tap(() => this.auth.endSession()));
  }
}
