import { DatePipe, DecimalPipe } from '@angular/common';
import { Component, computed, inject, input, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { AreaChart, BarChart } from '../../shared/charts/axis-charts';
import { DonutChart } from '../../shared/charts/donut-chart';
import { CategoryBadge } from '../../shared/components/category-badge/category-badge';
import { EmptyState } from '../../shared/components/empty-state/empty-state';
import { MonthPicker } from '../../shared/components/month-picker/month-picker';
import { TODAY } from '../../shared/date/date-range';
import { formatPeriod, isValidPeriod, periodRange, toPeriod } from '../../shared/date/month';
import { MoneyPipe } from '../../shared/pipes/money.pipe';
import { BudgetBar } from '../budgets/budget-bar/budget-bar';
import { LEVEL_TONES } from '../budgets/budget.models';
import { CategoriesService } from '../categories/categories.service';
import { ReportsService } from '../reports/reports.service';
import { TransactionFormModal } from '../transactions/transaction-form-modal/transaction-form-modal';
import { TransactionType } from '../transactions/transaction.models';
import { upcomingPayments } from './dashboard.models';
import { DashboardService } from './dashboard.service';
import { GroupSummaryCard } from './group-summary-card';
import { valueOrNothing } from '../../shared/charts/chart-theme';

/** Dashboard'da gösterilen kategori bütçesi sayısı; fazlası "Tüm bütçeler" bağlantısında. */
const BUDGET_ROWS = 5;

/**
 * Dashboard (plan §14.2 #2). Ay ?period=2026-12 ile URL'de (yoksa bu ay). KPI kartları, kategori dağılımı (donut),
 * son 6 ay gelir–gider (sütun), ayın günlük harcaması (alan), bütçe çubukları, yaklaşan ödemeler ve son işlemler.
 * Hiç işlem yoksa (ilk kullanım) yalnızca "İlk gelirini ekle" boş durumu gösterilir.
 */
@Component({
  selector: 'app-dashboard',
  imports: [
    DatePipe,
    DecimalPipe,
    RouterLink,
    MoneyPipe,
    MonthPicker,
    EmptyState,
    CategoryBadge,
    BudgetBar,
    DonutChart,
    BarChart,
    AreaChart,
    TransactionFormModal,
    GroupSummaryCard,
  ],
  templateUrl: './dashboard.html',
  styles: `
    .kpi-icon { width: 40px; height: 40px; border-radius: .625rem; display: grid; place-items: center; font-size: 1.15rem; }
    .list-group-item { padding-left: 0; padding-right: 0; }
    .row-amount { white-space: nowrap; }
    .min-w-0 { min-width: 0; } /* flex çocuğu taşmasın, text-truncate çalışsın */
  `,
})
export class Dashboard {
  /** Hata veren grafik kaynağını şablonda patlamadan okur (bkz. chart-theme.ts). */
  protected readonly valueOrNothing = valueOrNothing;

  private readonly dashboardService = inject(DashboardService);
  private readonly reports = inject(ReportsService);
  private readonly categoriesService = inject(CategoriesService);
  private readonly router = inject(Router);
  private readonly today = inject(TODAY);

  /** ?period=2026-12; yoksa ya da geçersizse bu ay. */
  readonly period = input<string>();

  protected readonly thisMonth = toPeriod(this.today());
  protected readonly activePeriod = computed(() => {
    const value = this.period();
    return isValidPeriod(value) ? value : this.thisMonth;
  });
  protected readonly periodLabel = computed(() => formatPeriod(this.activePeriod()));
  protected readonly range = computed(() => periodRange(this.activePeriod()));
  protected readonly tones = LEVEL_TONES;

  // ---------- veri: dört istek paralel ----------

  protected readonly summary = rxResource({
    params: () => this.activePeriod(),
    stream: ({ params }) => this.dashboardService.summary(params),
  });
  protected readonly distribution = rxResource({
    params: () => this.range(),
    stream: ({ params }) => this.reports.categoryDistribution({ type: 'EXPENSE', ...params }),
  });
  /** Son 6 ay bugüne göre (seçilen aydan bağımsız): trendin amacı son durumu göstermek. */
  protected readonly trend = rxResource({ stream: () => this.reports.monthlyTrend(6) });
  protected readonly daily = rxResource({
    params: () => this.activePeriod(),
    stream: ({ params }) => this.reports.dailySpending(params),
  });

  protected readonly data = computed(() => (this.summary.hasValue() ? this.summary.value() : undefined));
  protected readonly loadFailed = computed(() => this.summary.status() === 'error');
  /** Hiç işlem yok (son işlemler aydan bağımsız): ilk kullanım. */
  protected readonly firstUse = computed(() => this.data()?.recentTransactions.length === 0);

  protected readonly totalBudget = computed(() => this.data()?.budgets.find((b) => b.category === null) ?? null);
  /** En dolu kategori bütçeleri önce: dashboard'da dikkat isteyen üstte. */
  private readonly sortedBudgets = computed(() =>
    (this.data()?.budgets ?? []).filter((b) => b.category !== null).sort((a, b) => b.percent - a.percent),
  );
  protected readonly categoryBudgets = computed(() => this.sortedBudgets().slice(0, BUDGET_ROWS));
  protected readonly hiddenBudgets = computed(() => Math.max(this.sortedBudgets().length - BUDGET_ROWS, 0));

  protected readonly upcoming = computed(() => {
    const data = this.data();
    return data ? upcomingPayments(data.upcomingSubscriptions, data.upcomingBills, this.today()) : [];
  });

  // ---------- gelir / gider ekleme ----------

  /** Açık pencerenin türü; undefined kapalı. */
  protected readonly adding = signal<TransactionType | undefined>(undefined);
  /** Kategoriler yalnızca pencere açılınca, o türün kategorileri yüklenir. */
  private readonly categoriesResource = rxResource({
    params: () => this.adding(),
    stream: ({ params }) => this.categoriesService.list(params),
    defaultValue: [],
  });
  protected readonly categories = computed(() =>
    this.categoriesResource.hasValue() ? this.categoriesResource.value() : [],
  );

  protected onSaved(): void {
    this.adding.set(undefined);
    this.reload(); // backend önbelleği yazmada silindi; yeni veriler gelir
  }

  protected reload(): void {
    this.summary.reload();
    this.distribution.reload();
    this.trend.reload();
    this.daily.reload();
  }

  // ---------- gezinme ----------

  protected selectPeriod(period: string): void {
    void this.router.navigate([], {
      queryParams: { period: period === this.thisMonth ? null : period },
      queryParamsHandling: 'merge',
      replaceUrl: true,
    });
  }

  /** Donut dilimi → o kategorinin o aydaki giderleri. */
  protected openCategory(categoryId: string): void {
    void this.router.navigate(['/expenses'], { queryParams: { categoryIds: categoryId, ...this.range() } });
  }
}
