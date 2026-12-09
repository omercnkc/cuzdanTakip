import { HttpErrorResponse, HttpInterceptorFn, HttpRequest } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, switchMap, throwError } from 'rxjs';
import { ToastService } from '../services/toast.service';
import { isApiUrl, isAuthUrl, isPublicAuthUrl } from './auth-urls';
import { AuthService } from './auth.service';

/**
 * 1) Kendi API'mize giden isteklere Bearer token ekler.
 * 2) 401'de tek bir refresh yapar (eşzamanlı istekler AuthService.refresh() içinde aynı isteği bekler),
 *    isteği yeni token'la bir kez tekrarlar. Refresh başarısızsa login'e yönlendirir.
 *
 * Zincirin en içinde durur: 401'i ErrorInterceptor'dan önce görür, toparlanırsa hata dışarı çıkmaz.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!isApiUrl(req.url) || isPublicAuthUrl(req.url)) {
    return next(req);
  }

  const auth = inject(AuthService);
  const router = inject(Router);
  const toast = inject(ToastService);
  const sentToken = auth.accessToken();

  return next(withToken(req, sentToken)).pipe(
    catchError((error: unknown) => {
      if (!(error instanceof HttpErrorResponse) || error.status !== 401 || isAuthUrl(req.url)) {
        return throwError(() => error);
      }

      // Başka bir istek token'ı zaten yenilediyse tekrar refresh atmadan yeni token'la dene
      const current = auth.accessToken();
      if (current && current !== sentToken) {
        return next(withToken(req, current));
      }

      return auth.refresh().pipe(
        catchError(() => {
          if (auth.markSessionExpired()) {
            toast.warning('Oturumunuz sona erdi', 'Lütfen tekrar giriş yapın.');
            void router.navigate(['/login'], { queryParams: { returnUrl: router.url } });
          }
          return throwError(() => error);
        }),
        // Tekrar gönderilen istek yine 401 alırsa hata olduğu gibi iletilir (döngü yok)
        switchMap((token) => next(withToken(req, token))),
      );
    }),
  );
};

function withToken(req: HttpRequest<unknown>, token: string | null): HttpRequest<unknown> {
  return token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
}

