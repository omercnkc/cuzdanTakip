import { Component, inject } from '@angular/core';
import { LayoutService } from '../layout.service';

/** Üst bar: mobil menü düğmesi ve sayfa başlığı. Faz 1: profil menüsü/çıkış, Faz 6: bildirim zili. */
@Component({
  selector: 'app-topbar',
  template: `
    <header class="topbar">
      <button type="button" class="btn btn-light d-lg-none" aria-label="Menüyü aç"
              [attr.aria-expanded]="layout.sidebarOpen()" (click)="layout.toggleSidebar()">
        <i class="bi bi-list fs-5" aria-hidden="true"></i>
      </button>
      <h1 class="h5 mb-0 text-truncate">{{ layout.pageTitle() }}</h1>
      <div class="ms-auto d-flex align-items-center gap-2">
        <!-- Faz 6: bildirim zili · Faz 1: profil menüsü -->
      </div>
    </header>
  `,
  styles: `
    @import "styles/variables";
    .topbar { position: sticky; top: 0; z-index: 1030; height: $topbar-height;
      display: flex; align-items: center; gap: .75rem; padding: 0 1.25rem;
      background: rgba(255, 255, 255, .9); backdrop-filter: blur(6px);
      border-bottom: 1px solid $card-border-color; }
  `,
})
export class Topbar {
  protected readonly layout = inject(LayoutService);
}
