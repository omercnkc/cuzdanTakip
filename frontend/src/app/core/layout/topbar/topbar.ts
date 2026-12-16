import { Component, ElementRef, inject, signal, viewChild } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../auth/auth.service';
import { LayoutService } from '../layout.service';
import { NotificationBell } from '../notification-bell/notification-bell';

/** Üst bar: mobil menü düğmesi, sayfa başlığı, bildirim zili (6.12) ve kullanıcı menüsü (profil, çıkış). */
@Component({
  selector: 'app-topbar',
  imports: [RouterLink, NotificationBell],
  host: {
    '(document:click)': 'closeMenuOnOutsideClick($event)',
    '(document:keydown.escape)': 'menuOpen.set(false)',
  },
  template: `
    <header class="topbar">
      <button type="button" class="btn btn-light d-lg-none" aria-label="Menüyü aç"
              [attr.aria-expanded]="layout.sidebarOpen()" (click)="layout.toggleSidebar()">
        <i class="bi bi-list fs-5" aria-hidden="true"></i>
      </button>
      <h1 class="h5 mb-0 text-truncate">{{ layout.pageTitle() }}</h1>
      <div class="ms-auto d-flex align-items-center gap-2">
        <app-notification-bell />
        <div class="dropdown" #userMenu>
          <button type="button" class="btn btn-light user-btn d-flex align-items-center gap-2" aria-haspopup="menu"
                  [attr.aria-expanded]="menuOpen()" (click)="menuOpen.set(!menuOpen())">
            <span class="avatar" aria-hidden="true">{{ initials() }}</span>
            <span class="d-none d-sm-inline text-truncate" style="max-width: 160px">{{ auth.fullName() }}</span>
            <i class="bi bi-chevron-down small" aria-hidden="true"></i>
          </button>
          @if (menuOpen()) {
            <ul class="dropdown-menu dropdown-menu-end show mt-1" role="menu"
                animate.enter="menu-enter" animate.leave="menu-leave">
              <li class="px-3 py-2 small text-body-secondary text-truncate">{{ auth.currentUser()?.email }}</li>
              <li><hr class="dropdown-divider" /></li>
              <li>
                <a class="dropdown-item" role="menuitem" routerLink="/profile" (click)="menuOpen.set(false)">
                  <i class="bi bi-person-circle me-2" aria-hidden="true"></i>Profil
                </a>
              </li>
              <li>
                <button type="button" class="dropdown-item text-danger" role="menuitem" (click)="logout()">
                  <i class="bi bi-box-arrow-right me-2" aria-hidden="true"></i>Çıkış yap
                </button>
              </li>
            </ul>
          }
        </div>
      </div>
    </header>
  `,
  styles: `
    @import "styles/variables";
    // Üst çubuk: zeminle aynı mavi-gri tonda, yarı saydam; içerik altından kayarken bulanıklaşır.
    // Sayfa başlığı burada büyük ve sıkı; sağda bildirim zili ve kullanıcı "kartı".
    .topbar { position: sticky; top: 0; z-index: 1030; height: $topbar-height;
      display: flex; align-items: center; gap: .75rem; padding: 0 1.5rem;
      background: rgba($body-bg, .82); backdrop-filter: saturate(1.4) blur(10px);
      border-bottom: 1px solid rgba($border-color, .9); }
    h1 { font-size: 1.25rem; font-weight: 650; letter-spacing: -.02em; color: $headings-color; }
    .dropdown-menu { right: 0; left: auto; position: absolute; min-width: 14rem; }
    .user-btn { border-radius: 50rem; padding: .25rem .75rem .25rem .25rem; box-shadow: $box-shadow-sm; }
    .avatar { width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center;
      background: $sidebar-bg; color: #fff; font-size: .75rem; font-weight: 600; letter-spacing: .02em; }
    // Ok işareti menü açıkken yarım tur döner. Durumu ayrı bir sınıf değil, düğmenin zaten taşıdığı
    // aria-expanded özniteliği verir: erişilebilirlik bilgisi ile görünüm aynı kaynaktan gelir.
    .user-btn .bi-chevron-down { display: inline-block; transition: transform .3s cubic-bezier(.22, 1, .36, 1); }
    .user-btn[aria-expanded="true"] .bi-chevron-down { transform: rotate(180deg); }
    @media (prefers-reduced-motion: reduce) { .user-btn .bi-chevron-down { transition: none; } }
  `,
})
export class Topbar {
  protected readonly layout = inject(LayoutService);
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly userMenu = viewChild.required<ElementRef<HTMLElement>>('userMenu');

  protected readonly menuOpen = signal(false);

  protected initials(): string {
    const user = this.auth.currentUser();
    return user ? `${user.firstName.charAt(0)}${user.lastName.charAt(0)}`.toLocaleUpperCase('tr-TR') : '';
  }

  protected closeMenuOnOutsideClick(event: MouseEvent): void {
    // Yalnızca kullanıcı menüsünün dışı: zile tıklanınca da bu menü kapanır
    if (this.menuOpen() && !this.userMenu().nativeElement.contains(event.target as Node)) {
      this.menuOpen.set(false);
    }
  }

  protected logout(): void {
    this.menuOpen.set(false);
    // AuthService.logout sunucu hatasında da yerel oturumu temizler; yönlendirme her durumda yapılır
    this.auth.logout().subscribe(() => void this.router.navigate(['/login'], { replaceUrl: true }));
  }
}
