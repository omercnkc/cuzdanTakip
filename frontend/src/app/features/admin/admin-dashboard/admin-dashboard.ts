import { DecimalPipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { LineChart } from '../../../shared/charts/axis-charts';
import { SeriesChartData } from '../../../shared/charts/chart.models';
import { AdminDashboard as DashboardData, MonthlyCount } from '../admin.models';
import { AdminService } from '../admin.service';

/** Bir KPI kartı. value null: ilgili servis yanıt vermedi (backend fallback) → "—" ve açıklama. */
interface Kpi {
  key: string;
  label: string;
  icon: string;
  tone: string;
  value: number | null;
  hint?: string;
}

export const REGISTRATION_RANGES = [6, 12, 24] as const;
type RegistrationRange = (typeof REGISTRATION_RANGES)[number];

/**
 * Yönetim özeti (plan §14.3 A1, görev 7.6). Yalnızca toplu sayılar: kullanıcı sayıları auth-service'in kendisinden,
 * işlem ve grup sayıları Feign (S6, S7) ile gelir. Bu servislerden biri kapalıysa kartı "—" olur, panelin
 * geri kalanı çalışır. Aylık kayıt grafiği 6/12/24 ay seçilebilir.
 */
@Component({
  selector: 'app-admin-dashboard',
  imports: [DecimalPipe, LineChart],
  templateUrl: './admin-dashboard.html',
  styles: `
    .kpi-icon { width: 40px; height: 40px; border-radius: .625rem; display: grid; place-items: center; font-size: 1.15rem; }
    .min-w-0 { min-width: 0; }
  `,
})
export class AdminDashboard {
  private readonly admin = inject(AdminService);

  private readonly summary = rxResource({ stream: () => this.admin.dashboard() });
  protected readonly data = computed<DashboardData | null>(() => (this.summary.hasValue() ? this.summary.value() : null));
  protected readonly loadFailed = computed(() => this.summary.status() === 'error');

  protected readonly ranges = REGISTRATION_RANGES;
  protected readonly months = signal<RegistrationRange>(12);
  private readonly registrations = rxResource({
    params: () => this.months(),
    stream: ({ params }) => this.admin.registrations(params),
  });
  protected readonly chartLoading = this.registrations.isLoading;
  protected readonly chartFailed = computed(() => this.registrations.status() === 'error');
  protected readonly chart = computed<SeriesChartData | null>(() =>
    this.registrations.hasValue() ? toChart(this.registrations.value()) : null,
  );
  /** Seçili dönemdeki toplam kayıt: grafiğin başlığında. */
  protected readonly periodTotal = computed(() =>
    this.registrations.hasValue() ? this.registrations.value().reduce((sum, m) => sum + m.count, 0) : null,
  );

  /** Plan A1'in dört ana kartı. */
  protected readonly primary = computed<Kpi[]>(() => {
    const d = this.data();
    return [
      { key: 'users', label: 'Toplam kullanıcı', icon: 'bi-people', tone: 'primary', value: d?.users.total ?? null },
      { key: 'new', label: 'Bu ay yeni kayıt', icon: 'bi-person-plus', tone: 'success', value: d?.users.newThisMonth ?? null },
      {
        key: 'groups', label: 'Aktif grup', icon: 'bi-diagram-3', tone: 'info', value: d?.groups.active ?? null,
        hint: d && d.groups.active === null ? GROUP_DOWN : undefined,
      },
      {
        key: 'transactions', label: 'Toplam işlem', icon: 'bi-receipt', tone: 'warning', value: d?.budget.totalTransactions ?? null,
        hint: d && d.budget.totalTransactions === null ? BUDGET_DOWN : undefined,
      },
    ];
  });

  /** İkincil sayılar: küçük liste. */
  protected readonly secondary = computed<Kpi[]>(() => {
    const d = this.data();
    if (!d) return [];
    return [
      { key: 'active', label: 'Aktif hesap', icon: 'bi-person-check', tone: 'success', value: d.users.active },
      { key: 'banned', label: 'Engelli hesap', icon: 'bi-person-slash', tone: 'danger', value: d.users.banned },
      { key: 'monthly', label: 'Bu ayki işlem', icon: 'bi-calendar3', tone: 'warning', value: d.budget.monthlyTransactions, hint: BUDGET_DOWN },
      { key: 'subs', label: 'Aktif abonelik', icon: 'bi-arrow-repeat', tone: 'warning', value: d.budget.activeSubscriptions, hint: BUDGET_DOWN },
      { key: 'allGroups', label: 'Toplam grup', icon: 'bi-people', tone: 'info', value: d.groups.total, hint: GROUP_DOWN },
      { key: 'groupExpenses', label: 'Grup harcaması (adet)', icon: 'bi-cash-stack', tone: 'info', value: d.groups.totalExpenses, hint: GROUP_DOWN },
    ];
  });

  protected retry(): void {
    this.summary.reload();
  }

  protected retryChart(): void {
    this.registrations.reload();
  }
}

const BUDGET_DOWN = 'Bütçe servisine ulaşılamadı';
const GROUP_DOWN = 'Grup servisine ulaşılamadı';

function toChart(months: MonthlyCount[]): SeriesChartData {
  return { categories: months.map((m) => m.month), series: [{ name: 'Yeni kayıt', data: months.map((m) => m.count) }] };
}
