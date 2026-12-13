import { HttpClient } from '@angular/common/http';
import { computed, inject, Injectable, signal } from '@angular/core';
import { catchError, finalize, map, Observable, of, shareReplay, tap, throwError } from 'rxjs';
import { formRequest, silentRequest } from '../interceptors/http-context';
import { AUTH_URL } from './auth-urls';
import { LoginRequest, LoginResponse, RegisterRequest, User } from './auth.models';

/**
 * Oturumun tek doğruluk kaynağı.
 *
 * Access token yalnızca bellekte (signal) tutulur; sayfa yenilenince kaybolur ve HttpOnly refresh
 * çereziyle (Path=/api/auth) sessizce yeniden alınır. localStorage kullanılmaz (XSS ile çalınamaz).
 */
@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);

  private readonly _accessToken = signal<string | null>(null);
  private readonly _user = signal<User | null>(null);

  /** Devam eden refresh isteği; eşzamanlı çağrılar aynı isteği paylaşır (backend token'ı GETDEL ile döndürür). */
  private refreshInFlight$: Observable<string> | null = null;

  /** Oturum düşüşü bu oturum için kullanıcıya bildirildi mi? (Eşzamanlı 401'lerde tek toast/yönlendirme) */
  private expiryHandled = true;

  readonly accessToken = this._accessToken.asReadonly();
  readonly currentUser = this._user.asReadonly();
  readonly isAuthenticated = computed(() => this._accessToken() !== null);
  readonly isAdmin = computed(() => this._user()?.role === 'ADMIN');
  readonly fullName = computed(() => {
    const user = this._user();
    return user ? `${user.firstName} ${user.lastName}` : '';
  });

  login(request: LoginRequest): Observable<User> {
    return this.http
      .post<LoginResponse>(`${AUTH_URL}/login`, request, { withCredentials: true, context: formRequest() })
      .pipe(map((response) => this.applySession(response)));
  }

  /** Kayıt oturum açmaz; kayıt ekranı başarılı kayıttan sonra login'e yönlendirir. */
  register(request: RegisterRequest): Observable<User> {
    return this.http.post<User>(`${AUTH_URL}/register`, request, { context: formRequest() });
  }

  /**
   * Refresh çereziyle yeni access token alır. Başarısızsa yerel oturum temizlenir ve hata iletilir.
   * Toast gösterilmez: 401 burada "oturum yok" demektir, kullanıcıya hata değildir.
   */
  refresh(): Observable<string> {
    if (!this.refreshInFlight$) {
      this.refreshInFlight$ = this.http
        .post<LoginResponse>(`${AUTH_URL}/refresh`, null, { withCredentials: true, context: silentRequest() })
        .pipe(
          map((response) => {
            this.applySession(response);
            return response.accessToken;
          }),
          catchError((error: unknown) => {
            this.clearSession();
            return throwError(() => error);
          }),
          finalize(() => (this.refreshInFlight$ = null)),
          shareReplay({ bufferSize: 1, refCount: false }),
        );
    }
    return this.refreshInFlight$;
  }

  /** Uygulama açılışında (provideAppInitializer) çağrılır; hiçbir durumda hata fırlatmaz. */
  restoreSession(): Observable<void> {
    return this.refresh().pipe(
      map(() => undefined),
      catchError(() => of(undefined)),
    );
  }

  /** Sunucu tarafı başarısız olsa bile yerel oturum temizlenir. */
  logout(): Observable<void> {
    if (!this._accessToken()) {
      this.expiryHandled = true;
      this.clearSession();
      return of(undefined);
    }
    // Bearer başlığını authInterceptor ekler
    return this.http
      .post<void>(`${AUTH_URL}/logout`, null, { withCredentials: true, context: silentRequest() })
      .pipe(
        catchError(() => of(undefined)),
        tap(() => {
          this.expiryHandled = true; // bilinçli çıkış "oturum sona erdi" sayılmaz
          this.clearSession();
        }),
        map(() => undefined),
      );
  }

  /** Profil güncellendiğinde üst bardaki ad gibi alanların yenilenmesi için. */
  updateCurrentUser(user: User): void {
    this._user.set(user);
  }

  /** Şifre değişiminde backend yeni token döner (diğer oturumlar kapatılır). */
  applySession(response: LoginResponse): User {
    this._accessToken.set(response.accessToken);
    this._user.set(response.user);
    this.expiryHandled = false;
    return response.user;
  }

  /**
   * Refresh başarısız olduğunda interceptor çağırır. Yalnızca açık bir oturum düştüğünde ve ilk çağrıda
   * true döner; böylece eşzamanlı 401'ler tek toast ve tek yönlendirme üretir. Hiç giriş yapmamış
   * kullanıcıyı korumalı sayfadan guard'lar (1.13) uzaklaştırır.
   */
  markSessionExpired(): boolean {
    if (this.expiryHandled) {
      return false;
    }
    this.expiryHandled = true;
    return true;
  }

  /** Hesap kapatma gibi sunucunun oturumu zaten sonlandırdığı durumlar: "oturum sona erdi" toast'ı çıkmaz. */
  endSession(): void {
    this.expiryHandled = true;
    this.clearSession();
  }

  clearSession(): void {
    this._accessToken.set(null);
    this._user.set(null);
  }
}
