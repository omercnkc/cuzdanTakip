import { registerLocaleData } from '@angular/common';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import localeTr from '@angular/common/locales/tr';
import {
  ApplicationConfig,
  DEFAULT_CURRENCY_CODE,
  inject,
  LOCALE_ID,
  provideAppInitializer,
  provideBrowserGlobalErrorListeners,
} from '@angular/core';
import { provideRouter, TitleStrategy, withComponentInputBinding, withInMemoryScrolling } from '@angular/router';
import { routes } from './app.routes';
import { AuthService } from './core/auth/auth.service';
import { errorInterceptor } from './core/interceptors/error.interceptor';
import { loadingInterceptor } from './core/interceptors/loading.interceptor';
import { AppTitleStrategy } from './core/layout/app-title.strategy';

// Türkçe tarih/sayı biçimleri (DatePipe, DecimalPipe, MoneyPipe)
registerLocaleData(localeTr);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding(), withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
    // Sıra önemli: loading en dışta (her isteği sayar), error içte (hatayı yakalayıp toast gösterir).
    // Faz 1.12: authInterceptor buraya eklenecek.
    provideHttpClient(withInterceptors([loadingInterceptor, errorInterceptor])),
    // Sayfa yenilenince oturumu refresh çereziyle geri getirir; ilk ekran (ve guard'lar) bunu bekler.
    provideAppInitializer(() => inject(AuthService).restoreSession()),
    { provide: TitleStrategy, useClass: AppTitleStrategy },
    { provide: LOCALE_ID, useValue: 'tr-TR' },
    { provide: DEFAULT_CURRENCY_CODE, useValue: 'TRY' },
  ],
};
