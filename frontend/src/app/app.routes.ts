import { Routes } from '@angular/router';
import { MainLayout } from './core/layout/main-layout/main-layout';
import { NAV_SECTIONS } from './core/layout/nav-items';

const comingSoon = () => import('./features/coming-soon/coming-soon').then((m) => m.ComingSoon);

/** Henüz yapılmamış menü öğeleri: her faz tamamlandıkça gerçek feature rotasıyla değiştirilir. */
const placeholderRoutes: Routes = NAV_SECTIONS.flatMap((s) => s.items)
  .filter((item) => item.path !== '/dashboard')
  .map((item) => ({
    path: item.path.slice(1),
    title: item.label,
    data: { phase: item.phase },
    loadComponent: comingSoon,
  }));

export const routes: Routes = [
  {
    path: '',
    component: MainLayout,
    // Faz 1.13: canActivate: [authGuard]
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        title: 'Dashboard',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      ...placeholderRoutes,
    ],
  },
  {
    path: '**',
    title: 'Sayfa bulunamadı',
    loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
  },
];
