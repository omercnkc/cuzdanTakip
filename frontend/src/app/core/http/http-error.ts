import { HttpErrorResponse } from '@angular/common/http';
import { ApiError, isApiError } from '../../shared/models/api-error.model';

export interface ErrorText {
  message: string;
  detail?: string;
}

/** Backend gövdesi (standart ErrorResponse) varsa onu, yoksa null döner. */
export function apiErrorOf(error: unknown): ApiError | null {
  return error instanceof HttpErrorResponse && isApiError(error.error) ? error.error : null;
}

/**
 * Bir HTTP hatası için kullanıcıya gösterilecek metin (PROJE_PLANI §9.4).
 * Hem ErrorInterceptor (toast) hem form ekranları (form üstü uyarı) aynı metinleri kullanır.
 */
export function describeHttpError(error: unknown): ErrorText {
  if (!(error instanceof HttpErrorResponse)) {
    return { message: 'Beklenmeyen bir hata oluştu' };
  }
  const body = apiErrorOf(error);
  if (error.status === 0) {
    return { message: 'Sunucuya ulaşılamıyor', detail: 'İnternet bağlantınızı kontrol edip tekrar deneyin.' };
  }
  if (error.status >= 500) {
    // İç detay gösterilmez; destek kodu ile loglarda iz sürülebilir
    const supportCode = body?.correlationId?.slice(0, 8);
    return {
      message: 'Bir sorun oluştu, lütfen daha sonra tekrar deneyin',
      detail: supportCode ? `Destek kodu: ${supportCode}` : undefined,
    };
  }
  // 4xx: backend'in Türkçe mesajı kullanıcıya gösterilebilir niteliktedir
  return { message: body?.message ?? 'İstek işlenemedi' };
}
