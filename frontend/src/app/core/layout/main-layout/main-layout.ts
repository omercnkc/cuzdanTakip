import { Component, computed, DestroyRef, inject, input } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { LayoutService } from '../layout.service';
import { NavKind } from '../nav-items';
import { Sidebar } from '../sidebar/sidebar';
import { Topbar } from '../topbar/topbar';

/**
 * Giriş yapılmış sayfaların ortak düzeni. Kullanıcı sayfaları authGuard, yönetim paneli (`/admin/**`)
 * adminGuard ile korunur; hangi menünün çizileceği rota verisindeki `nav` değerinden gelir (app.routes.ts).
 */
@Component({
  selector: 'app-main-layout',
  imports: [RouterOutlet, Sidebar, Topbar],
  host: { '(document:keydown.escape)': 'layout.closeSidebar()' },
  template: `
    <app-sidebar [kind]="navKind()" />
    @if (layout.sidebarOpen()) {
      <div class="sidebar-backdrop d-lg-none" (click)="layout.closeSidebar()" aria-hidden="true"></div>
    }
    <div class="main">
      <app-topbar />
      <main class="content">
        <router-outlet />
      </main>
    </div>
  `,
  styles: `
    @import "styles/variables";
    .main { min-height: 100vh; display: flex; flex-direction: column; }
    @media (min-width: 992px) { .main { margin-left: $sidebar-width; } }
    .content { flex: 1; padding: 1.5rem 1.25rem; max-width: 1400px; width: 100%; }
    .sidebar-backdrop { position: fixed; inset: 0; background: rgba(15, 23, 42, .5); z-index: 1040; }
  `,
})
export class MainLayout {
  protected readonly layout = inject(LayoutService);

  /** withComponentInputBinding: `data: { nav: 'admin' }` buraya bağlanır; veri yoksa undefined gelir. */
  readonly nav = input<NavKind>();
  protected readonly navKind = computed<NavKind>(() => this.nav() ?? 'user');

  constructor() {
    // Mobilde bir menü öğesine tıklanınca (sayfa değişince) menü kapansın
    inject(Router).events
      .pipe(filter((e) => e instanceof NavigationEnd), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => this.layout.closeSidebar());
  }
}
