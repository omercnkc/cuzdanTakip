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
          <button type="button" class="btn btn-light d-flex align-items-center gap-2" aria-haspopup="menu"
                  [attr.aria-expanded]="menuOpen()" (click)="menuOpen.set(!menuOpen())">
            <span class="avatar" aria-hidden="true">{{ initials() }}</span>
            <span class="d-none d-sm-inline text-truncate" style="max-width: 160px">{{ auth.fullName() }}</span>
            <i class="bi bi-chevron-down small" aria-hidden="true"></i>
          </button>
          @if (menuOpen()) {
            <ul class="dropdown-menu dropdown-menu-end show mt-1" role="menu">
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
    .topbar { position: sticky; top: 0; z-index: 1030; height: $topbar-height;
      display: flex; align-items: center; gap: .75rem; padding: 0 1.25rem;
      background: rgba(255, 255, 255, .9); backdrop-filter: blur(6px);
      border-bottom: 1px solid $card-border-color; }
    .dropdown-menu { right: 0; left: auto; position: absolute; }
    .avatar { width: 30px; height: 30px; border-radius: 50%; display: grid; place-items: center;
      background: rgba($primary, .12); color: $primary; font-size: .75rem; font-weight: 600; }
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
