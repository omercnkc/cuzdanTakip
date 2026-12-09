import { environment } from '../../../environments/environment';

export const AUTH_URL = `${environment.apiUrl}/auth`;

/** Bearer başlığı eklenmeyen herkese açık auth uçları (refresh çerezle çalışır). */
const PUBLIC_AUTH_URLS = ['/login', '/register', '/refresh'].map((p) => AUTH_URL + p);

/** Kendi API'mize giden istek mi? Token yalnızca bunlara eklenir (dış servislere sızmaz). */
export function isApiUrl(url: string): boolean {
  return url === environment.apiUrl || url.startsWith(`${environment.apiUrl}/`);
}

export function isPublicAuthUrl(url: string): boolean {
  return PUBLIC_AUTH_URLS.some((u) => url === u || url.startsWith(`${u}?`));
}

/** /api/auth/* uçları: buradaki 401'ler (yanlış şifre, geçersiz çerez) refresh tetiklemez. */
export function isAuthUrl(url: string): boolean {
  return url === AUTH_URL || url.startsWith(`${AUTH_URL}/`);
}
