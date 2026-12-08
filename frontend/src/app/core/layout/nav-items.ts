/** Sol menü öğeleri (PROJE_PLANI §14.2). Faz alanı, henüz yapılmamış ekranlarda "yakında" sayfasında gösterilir. */
export interface NavItem {
  label: string;
  icon: string;
  path: string;
  phase: number;
}

export interface NavSection {
  title?: string;
  items: NavItem[];
}

export const NAV_SECTIONS: NavSection[] = [
  {
    items: [{ label: 'Dashboard', icon: 'bi-speedometer2', path: '/dashboard', phase: 4 }],
  },
  {
    title: 'Kişisel bütçe',
    items: [
      { label: 'Gelirler', icon: 'bi-arrow-down-circle', path: '/incomes', phase: 2 },
      { label: 'Giderler', icon: 'bi-arrow-up-circle', path: '/expenses', phase: 2 },
      { label: 'Faturalar', icon: 'bi-receipt', path: '/bills', phase: 3 },
      { label: 'Abonelikler', icon: 'bi-arrow-repeat', path: '/subscriptions', phase: 3 },
      { label: 'Bütçeler', icon: 'bi-pie-chart', path: '/budgets', phase: 3 },
      { label: 'Raporlar', icon: 'bi-bar-chart-line', path: '/reports', phase: 4 },
      { label: 'Kategoriler', icon: 'bi-tags', path: '/categories', phase: 2 },
    ],
  },
  {
    title: 'Ortak harcama',
    items: [{ label: 'Gruplar', icon: 'bi-people', path: '/groups', phase: 5 }],
  },
  {
    title: 'Hesap',
    items: [
      { label: 'Bildirimler', icon: 'bi-bell', path: '/notifications', phase: 6 },
      { label: 'Profil', icon: 'bi-person-circle', path: '/profile', phase: 1 },
    ],
  },
];
