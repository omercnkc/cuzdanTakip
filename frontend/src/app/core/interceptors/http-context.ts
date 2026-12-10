import { HttpContext, HttpContextToken } from '@angular/common/http';

/** true ise ErrorInterceptor bu isteğin hatası için toast göstermez (hata yine çağırana iletilir). */
export const SKIP_ERROR_TOAST = new HttpContextToken<boolean>(() => false);

/** true ise bu istek global yükleniyor çubuğunu tetiklemez (ör. 30 sn'lik bildirim sorgusu). */
export const SKIP_LOADING = new HttpContextToken<boolean>(() => false);

export const silentRequest = () => new HttpContext().set(SKIP_ERROR_TOAST, true).set(SKIP_LOADING, true);

/**
 * Form gönderimleri: hata toast yerine formun içinde (alan altı / form üstü) gösterilir.
 * Yükleniyor çubuğu çalışmaya devam eder.
 */
export const formRequest = () => new HttpContext().set(SKIP_ERROR_TOAST, true);
