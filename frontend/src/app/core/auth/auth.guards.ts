import { inject } from '@angular/core';
import { CanActivateFn, Router, RouterStateSnapshot, UrlTree } from '@angular/router';
import { ToastService } from '../services/toast.service';
import { AuthService } from './auth.service';

/*
 * Guard'lar yalnızca arayüzü korur; asıl yetki kontrolü backend'dedir (gateway JWT + servislerde rol).
 * Uygulama açılışındaki sessiz refresh (provideAppInitializer) guard'lardan önce biter; bu yüzden
 * signal'lar senkron okunabilir. UrlTree döndürmek, yönlendirmeyi Router'ın kendi akışında yapar.
 */

/** Giriş yapmamış kullanıcıyı, dönüş adresiyle birlikte login'e gönderir. */
export const authGuard: CanActivateFn = (_route, state) =>
  inject(AuthService).isAuthenticated() || loginRedirect(state);

/** Giriş yapmış kullanıcı login/kayıt sayfalarını görmez. */
export const guestGuard: CanActivateFn = () =>
  !inject(AuthService).isAuthenticated() || inject(Router).createUrlTree(['/dashboard']);

/** Yalnızca ADMIN; diğerleri dashboard'a döner ve uyarı görür. */
export const adminGuard: CanActivateFn = (_route, state) => {
  const auth = inject(AuthService);
  if (!auth.isAuthenticated()) {
    return loginRedirect(state);
  }
  if (auth.isAdmin()) {
    return true;
  }
  inject(ToastService).warning('Bu sayfaya erişim yetkiniz yok');
  return inject(Router).createUrlTree(['/dashboard']);
};

function loginRedirect(state: RouterStateSnapshot): UrlTree {
  return inject(Router).createUrlTree(['/login'], { queryParams: { returnUrl: state.url } });
}
