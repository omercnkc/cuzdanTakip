import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, forkJoin, map, Observable, of } from 'rxjs';
import { environment } from '../../../environments/environment';
import { silentRequest } from '../../core/interceptors/http-context';

export interface ServiceStatus {
  name: string;
  up: boolean;
}

const SERVICES = ['auth', 'budget', 'group', 'notification'];

/** Faz 0: gateway üzerinden her servisin /api/{servis}/ping ucunu yoklar. */
@Injectable({ providedIn: 'root' })
export class SystemStatusService {
  private readonly http = inject(HttpClient);

  check(): Observable<ServiceStatus[]> {
    return forkJoin(
      SERVICES.map((name) =>
        this.http.get(`${environment.apiUrl}/${name}/ping`, { context: silentRequest() }).pipe(
          map(() => ({ name, up: true })),
          catchError(() => of({ name, up: false })),
        ),
      ),
    );
  }

  /** Standart hata formatını ve ErrorInterceptor toast'unu denemek için bilerek 404 alır. */
  triggerError(): Observable<unknown> {
    return this.http.get(`${environment.apiUrl}/budget/ping/error`);
  }
}
