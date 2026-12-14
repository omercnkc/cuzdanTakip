import { Component, computed, inject, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { AuthService } from '../../auth/auth.service';
import { LayoutService } from '../layout.service';
import { ADMIN_NAV_SECTIONS, NAV_SECTIONS, NavKind } from '../nav-items';

/**
 * Sol menü. Aynı bileşen iki menüyü çizer: kullanıcı menüsü ve yönetim paneli menüsü (7.5).
 * Alt kısımdaki geçiş bağlantısı yalnızca ADMIN'e görünür; asıl koruma yine adminGuard ve backend'dedir.
 */
@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive],
  templateUrl: './sidebar.html',
  styleUrl: './sidebar.scss',
  host: { '[class.open]': 'layout.sidebarOpen()', '[class.admin]': "kind() === 'admin'" },
})
export class Sidebar {
  protected readonly layout = inject(LayoutService);
  protected readonly auth = inject(AuthService);

  readonly kind = input<NavKind>('user');

  protected readonly sections = computed(() => (this.kind() === 'admin' ? ADMIN_NAV_SECTIONS : NAV_SECTIONS));
  protected readonly home = computed(() => (this.kind() === 'admin' ? '/admin' : '/dashboard'));
}
