import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { catchError, throwError } from 'rxjs';
import { isApiUrl, isAuthUrl } from '../auth/auth-urls';
import { describeHttpError } from '../http/http-error';
import { ToastService } from '../services/toast.service';
import { SKIP_ERROR_TOAST } from './http-context';

/**
 * Backend hatalarını kullanıcıya gösterir (PROJE_PLANI §9.4). Hata her durumda çağırana iletilir;
 * böylece form ekranları validationErrors'u alanların altına basabilir.
 *
 * Auth uçları dışındaki 401'ler gösterilmez: onları AuthInterceptor yönetir (refresh + tekrar deneme,
 * olmazsa tek bir "oturum sona erdi" uyarısı ve login'e yönlendirme).
 */
export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const toast = inject(ToastService);

  return next(req).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && !req.context.get(SKIP_ERROR_TOAST) && !handledByAuth(req.url, error)) {
        showError(toast, error);
      }
      return throwError(() => error);
    }),
  );
};

function handledByAuth(url: string, error: HttpErrorResponse): boolean {
  return error.status === 401 && isApiUrl(url) && !isAuthUrl(url);
}

function showError(toast: ToastService, error: HttpErrorResponse): void {
  const { message, detail } = describeHttpError(error);
  toast.error(message, detail);
}
