/**
 * Login sonrası dönülecek adres. Yalnızca uygulama içi yollar kabul edilir; "//evil.com" veya
 * "/\\evil.com" gibi tarayıcının başka siteye çevirdiği değerler ve mutlak URL'ler reddedilir (open redirect).
 */
export function safeReturnUrl(value: string | null | undefined, fallback = '/dashboard'): string {
  if (!value || !value.startsWith('/') || value.startsWith('//') || value.startsWith('/\\')) {
    return fallback;
  }
  // Login/kayıt sayfasına geri dönmek döngü yaratır
  return /^\/(login|register)(\?|$)/.test(value) ? fallback : value;
}
