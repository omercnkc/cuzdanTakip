import { Injectable, signal } from '@angular/core';

/** Layout durumu: mobil menünün açık olup olmadığı ve üst barda görünen sayfa başlığı. */
@Injectable({ providedIn: 'root' })
export class LayoutService {
  readonly sidebarOpen = signal(false);
  readonly pageTitle = signal('');

  toggleSidebar(): void {
    this.sidebarOpen.update((open) => !open);
  }

  closeSidebar(): void {
    this.sidebarOpen.set(false);
  }
}
