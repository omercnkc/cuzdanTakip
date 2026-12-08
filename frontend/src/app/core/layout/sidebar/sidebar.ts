import { Component, inject } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { LayoutService } from '../layout.service';
import { NAV_SECTIONS } from '../nav-items';

@Component({
  selector: 'app-sidebar',
  imports: [RouterLink, RouterLinkActive],
  templateUrl: './sidebar.html',
  styleUrl: './sidebar.scss',
  host: { '[class.open]': 'layout.sidebarOpen()' },
})
export class Sidebar {
  protected readonly layout = inject(LayoutService);
  protected readonly sections = NAV_SECTIONS;
}
