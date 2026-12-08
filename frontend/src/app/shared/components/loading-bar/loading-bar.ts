import { Component, inject } from '@angular/core';
import { LoadingService } from '../../../core/services/loading.service';

/** Herhangi bir HTTP isteği sürerken sayfanın en üstünde ince, hareketli bir çubuk. */
@Component({
  selector: 'app-loading-bar',
  template: `
    @if (loading.isLoading()) {
      <div class="loading-bar" role="progressbar" aria-label="Yükleniyor"><span></span></div>
    }
  `,
  styles: `
    .loading-bar { position: fixed; inset: 0 0 auto 0; height: 3px; z-index: 1100; overflow: hidden;
      background: rgba(var(--bs-primary-rgb), .15); }
    .loading-bar span { position: absolute; inset: 0 auto 0 0; width: 40%;
      background: var(--bs-primary); animation: slide 1.1s ease-in-out infinite; }
    @keyframes slide { from { left: -40%; } to { left: 100%; } }
    @media (prefers-reduced-motion: reduce) { .loading-bar span { animation: none; width: 100%; } }
  `,
})
export class LoadingBar {
  protected readonly loading = inject(LoadingService);
}
