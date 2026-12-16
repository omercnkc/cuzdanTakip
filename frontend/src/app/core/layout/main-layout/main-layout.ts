import { Component, computed, DestroyRef, ElementRef, inject, input, viewChild } from '@angular/core';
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
    <a class="skip-link" href="#icerik" (click)="skipToContent($event)">İçeriğe geç</a>
    <app-sidebar [kind]="navKind()" />
    @if (layout.sidebarOpen()) {
      <div class="sidebar-backdrop d-lg-none" (click)="layout.closeSidebar()" aria-hidden="true"></div>
    }
    <div class="main">
      <app-topbar />
      <main class="content" id="icerik" tabindex="-1" #content>
        <router-outlet />
      </main>
    </div>
  `,
  styles: `
    @import "styles/variables";
    .main { min-height: 100vh; display: flex; flex-direction: column; }
    @media (min-width: 992px) { .main { margin-left: $sidebar-width; } }
    .content { flex: 1; padding: 1.75rem 1.5rem 2.5rem; max-width: 1440px; width: 100%; }
    @media (max-width: 575.98px) { .content { padding: 1.25rem 1rem 2rem; } }
    .content:focus { outline: none; }
    // Klavye kullanıcısı için ilk Tab: menüyü atlayıp doğrudan sayfa içeriğine geçiren bağlantı.
    // Odakta değilken ekran dışında durur, Tab ile gelince sol üstte görünür.
    .skip-link { position: fixed; top: .5rem; left: .5rem; z-index: 1100; padding: .5rem .875rem;
      background: $primary; color: #fff; border-radius: $border-radius; font-weight: 500;
      transform: translateY(-200%); }
    .skip-link:focus { transform: none; }
    .sidebar-backdrop { position: fixed; inset: 0; background: rgba($dark, .5); backdrop-filter: blur(2px); z-index: 1040; }
  `,
})
export class MainLayout {
  protected readonly layout = inject(LayoutService);

  /** withComponentInputBinding: `data: { nav: 'admin' }` buraya bağlanır; veri yoksa undefined gelir. */
  readonly nav = input<NavKind>();
  protected readonly navKind = computed<NavKind>(() => this.nav() ?? 'user');

  private readonly content = viewChild.required<ElementRef<HTMLElement>>('content');

  /** "İçeriğe geç": href'e bırakılırsa router URL'e #icerik ekler; onun yerine odağı doğrudan <main>'e ver. */
  protected skipToContent(event: Event): void {
    event.preventDefault();
    this.content().nativeElement.focus();
  }

  constructor() {
    // Mobilde bir menü öğesine tıklanınca (sayfa değişince) menü kapansın
    inject(Router).events
      .pipe(filter((e) => e instanceof NavigationEnd), takeUntilDestroyed(inject(DestroyRef)))
      .subscribe(() => this.layout.closeSidebar());
  }
}
