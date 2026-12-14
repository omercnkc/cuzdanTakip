import { Routes } from '@angular/router';
import { adminGuard, authGuard, guestGuard } from './core/auth/auth.guards';
import { MainLayout } from './core/layout/main-layout/main-layout';
import { NAV_SECTIONS } from './core/layout/nav-items';

const comingSoon = () => import('./features/coming-soon/coming-soon').then((m) => m.ComingSoon);
const transactionsPage = () =>
  import('./features/transactions/transactions-page/transactions-page').then((m) => m.TransactionsPage);

/** Gerçek ekranı olan menü öğeleri; geri kalanlar "yakında" sayfasına gider. */
const IMPLEMENTED = ['/dashboard', '/profile', '/incomes', '/expenses', '/categories', '/subscriptions', '/bills', '/budgets', '/reports', '/groups', '/notifications'];

/** Henüz yapılmamış menü öğeleri: her faz tamamlandıkça gerçek feature rotasıyla değiştirilir. */
const placeholderRoutes: Routes = NAV_SECTIONS.flatMap((s) => s.items)
  .filter((item) => !IMPLEMENTED.includes(item.path))
  .map((item) => ({
    path: item.path.slice(1),
    title: item.label,
    data: { phase: item.phase },
    loadComponent: comingSoon,
  }));

/** Yönetim paneli ekranları (7.6); menüdeki her öğenin (ADMIN_NAV_SECTIONS) burada rotası olmalı. */
const adminRoutes: Routes = [
  {
    path: 'dashboard',
    title: 'Yönetim özeti',
    loadComponent: () => import('./features/admin/admin-dashboard/admin-dashboard').then((m) => m.AdminDashboard),
  },
  {
    path: 'users',
    title: 'Kullanıcılar',
    loadComponent: () => import('./features/admin/admin-users/admin-users-page').then((m) => m.AdminUsersPage),
  },
  {
    path: 'categories',
    title: 'Sistem kategorileri',
    loadComponent: () =>
      import('./features/admin/admin-categories/admin-categories-page').then((m) => m.AdminCategoriesPage),
  },
  {
    path: 'announcements',
    title: 'Duyurular',
    loadComponent: () =>
      import('./features/admin/admin-announcements/admin-announcements-page').then((m) => m.AdminAnnouncementsPage),
  },
];

export const routes: Routes = [
  // Oturum gerektirmeyen ekranlar (layout dışında); giriş yapmış kullanıcı dashboard'a döner
  {
    path: 'login',
    title: 'Giriş yap',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
  },
  {
    path: 'register',
    title: 'Kayıt ol',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/register/register').then((m) => m.Register),
  },
  {
    path: '',
    component: MainLayout,
    // canActivateChild: layout içindeki sayfalar arası geçişte de kontrol (ör. çıkıştan sonra geri tuşu)
    canActivate: [authGuard],
    canActivateChild: [authGuard],
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      {
        path: 'dashboard',
        title: 'Dashboard',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.Dashboard),
      },
      {
        path: 'profile',
        title: 'Profil',
        loadComponent: () => import('./features/profile/profile').then((m) => m.Profile),
      },
      // Aynı bileşen; tip route data'dan input olarak gelir (withComponentInputBinding)
      { path: 'incomes', title: 'Gelirler', data: { type: 'INCOME' }, loadComponent: transactionsPage },
      { path: 'expenses', title: 'Giderler', data: { type: 'EXPENSE' }, loadComponent: transactionsPage },
      {
        path: 'categories',
        title: 'Kategoriler',
        loadComponent: () => import('./features/categories/categories-page/categories-page').then((m) => m.CategoriesPage),
      },
      {
        path: 'subscriptions',
        title: 'Abonelikler',
        loadComponent: () =>
          import('./features/subscriptions/subscriptions-page/subscriptions-page').then((m) => m.SubscriptionsPage),
      },
      {
        path: 'bills',
        title: 'Faturalar',
        loadComponent: () => import('./features/bills/bills-page/bills-page').then((m) => m.BillsPage),
      },
      {
        path: 'budgets',
        title: 'Bütçeler',
        loadComponent: () => import('./features/budgets/budgets-page/budgets-page').then((m) => m.BudgetsPage),
      },
      {
        path: 'reports',
        title: 'Raporlar',
        loadComponent: () => import('./features/reports/reports-page/reports-page').then((m) => m.ReportsPage),
      },
      {
        path: 'groups',
        title: 'Gruplar',
        loadComponent: () => import('./features/groups/groups-page/groups-page').then((m) => m.GroupsPage),
      },
      // Grup detayı 5.16–5.18'de; kart linkleri şimdiden çalışsın diye geçici sayfa
      {
        path: 'groups/:id',
        title: 'Grup detayı',
        loadComponent: () => import('./features/groups/group-detail/group-detail-page').then((m) => m.GroupDetailPage),
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'expenses' },
          {
            path: 'expenses',
            title: 'Grup harcamaları',
            loadComponent: () =>
              import('./features/groups/group-expenses/group-expenses-tab').then((m) => m.GroupExpensesTab),
          },
          {
            path: 'balances',
            title: 'Grup bakiyeleri',
            loadComponent: () => import('./features/groups/balances-tab/balances-tab').then((m) => m.BalancesTab),
          },
          {
            path: 'settlements',
            title: 'Grup ödemeleri',
            loadComponent: () => import('./features/groups/settlements-tab/settlements-tab').then((m) => m.SettlementsTab),
          },
          {
            path: 'members',
            title: 'Grup üyeleri',
            loadComponent: () => import('./features/groups/members-tab/members-tab').then((m) => m.MembersTab),
          },
          {
            path: 'stats',
            title: 'Grup istatistikleri',
            loadComponent: () => import('./features/groups/stats-tab/stats-tab').then((m) => m.StatsTab),
          },
        ],
      },
      {
        path: 'notifications',
        title: 'Bildirimler',
        loadComponent: () =>
          import('./features/notifications/notifications-page/notifications-page').then((m) => m.NotificationsPage),
      },
      ...placeholderRoutes,
    ],
  },
  {
    // Yönetim paneli: aynı layout, ayrı menü. canActivateChild, panel içindeki her geçişte rolü yeniden sorar
    // (ör. rolü düşürülen admin oturum yenilendikten sonra bir sonraki tıklamada panelden çıkar).
    path: 'admin',
    component: MainLayout,
    data: { nav: 'admin' },
    canActivate: [adminGuard],
    canActivateChild: [adminGuard],
    children: [{ path: '', pathMatch: 'full', redirectTo: 'dashboard' }, ...adminRoutes],
  },
  {
    path: '**',
    title: 'Sayfa bulunamadı',
    loadComponent: () => import('./features/not-found/not-found').then((m) => m.NotFound),
  },
];
