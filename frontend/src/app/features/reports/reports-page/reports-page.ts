import { DatePipe } from '@angular/common';
import { Component, computed, effect, inject, input } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AreaChart, BarChart, LineChart } from '../../../shared/charts/axis-charts';
import { DonutChart } from '../../../shared/charts/donut-chart';
import { DateRangePicker } from '../../../shared/components/date-range-picker/date-range-picker';
import { DateRange, TODAY } from '../../../shared/date/date-range';
import { formatPeriod } from '../../../shared/date/month';
import { TransactionType } from '../../transactions/transaction.models';
import { resolveReportFilter, TREND_MONTHS, TrendMonths } from '../reports.models';
import { ReportsService } from '../reports.service';
import { valueOrNothing } from '../../../shared/charts/chart-theme';

/** Backend'in "ödeme yöntemi belirtilmedi" dilimi; listede bu değerle filtre yok. */
const NO_METHOD_KEY = 'NONE';

/**
 * Raporlar ekranı (plan §14.2 #8): grafiklerin büyük hali. Filtreler URL'de
 * (?startDate=2026-12-01&endDate=2026-12-31&type=EXPENSE&months=12): sayfa paylaşılabilir, geri tuşu çalışır.
 *  - Tarih aralığı ve tür: kategori dağılımı, ödeme yöntemleri
 *  - Aralığın bitiş ayı: günlük harcama, bütçe vs gerçekleşen (backend bu uçlarda tek ay alır)
 *  - Ay sayısı (6/12/24): gelir–gider trendi (bugüne göre)
 */
@Component({
  selector: 'app-reports-page',
  imports: [DatePipe, ReactiveFormsModule, DateRangePicker, DonutChart, LineChart, AreaChart, BarChart],
  templateUrl: './reports-page.html',
})
export class ReportsPage {
  /** Hata veren kaynağı şablonda patlamadan okur (bkz. chart-theme.ts). */
  protected readonly valueOrNothing = valueOrNothing;

  private readonly reports = inject(ReportsService);
  private readonly router = inject(Router);
  private readonly today = inject(TODAY);

  // ---------- URL'deki filtreler (withComponentInputBinding) ----------
  readonly startDate = input<string>();
  readonly endDate = input<string>();
  readonly type = input<string>();
  readonly months = input<string>();

  protected readonly filter = computed(() =>
    resolveReportFilter(
      { startDate: this.startDate(), endDate: this.endDate(), type: this.type(), months: this.months() },
      this.today(),
    ),
  );
  protected readonly periodLabel = computed(() => formatPeriod(this.filter().period));
  protected readonly trendOptions = TREND_MONTHS;

  /** Tarih seçici Reactive Forms bileşeni (ControlValueAccessor); değeri URL'den gelir. */
  protected readonly rangeControl = new FormControl<DateRange>({ start: null, end: null }, { nonNullable: true });

  constructor() {
    // URL → seçici. emitEvent: false, yoksa valueChanges tetiklenip URL'ye geri yazılırdı (döngü).
    effect(() => {
      const { startDate, endDate } = this.filter();
      this.rangeControl.setValue({ start: startDate, end: endDate }, { emitEvent: false });
    });
    // Seçici → URL. Yarım aralık (tek uç seçili) yazılmaz: kullanıcı ikinci tarihi seçerken grafikler zıplamasın.
    this.rangeControl.valueChanges.pipe(takeUntilDestroyed()).subscribe(({ start, end }) => {
      if (start && end) {
        this.navigate({ startDate: start, endDate: end });
      }
    });
  }

  // ---------- veri: her grafik yalnızca kendi filtresi değişince yeniden istenir ----------

  private readonly rangeParams = computed(
    () => {
      const { startDate, endDate, type } = this.filter();
      return { startDate, endDate, type };
    },
    // Aynı değerli yeni nesne: istek tekrarlanmasın (ör. yalnızca months değişince)
    { equal: (a, b) => a.startDate === b.startDate && a.endDate === b.endDate && a.type === b.type },
  );
  private readonly period = computed(() => this.filter().period);
  private readonly trendMonths = computed(() => this.filter().months);

  protected readonly distribution = rxResource({
    params: () => this.rangeParams(),
    stream: ({ params }) => this.reports.categoryDistribution(params),
  });
  protected readonly paymentMethods = rxResource({
    params: () => this.rangeParams(),
    stream: ({ params }) => this.reports.paymentMethods(params),
  });
  protected readonly trend = rxResource({
    params: () => this.trendMonths(),
    stream: ({ params }) => this.reports.monthlyTrend(params),
  });
  protected readonly daily = rxResource({
    params: () => this.period(),
    stream: ({ params }) => this.reports.dailySpending(params),
  });
  protected readonly budgetVsActual = rxResource({
    params: () => this.period(),
    stream: ({ params }) => this.reports.budgetVsActual(params),
  });

  /** Yatay sütunlarda kategori başına ~48 px; az kategoride en az 260 px. */
  protected readonly budgetChartHeight = computed(() => {
    const count = this.budgetVsActual.hasValue() ? (this.budgetVsActual.value()?.categories.length ?? 0) : 0;
    return Math.max(260, count * 48 + 80);
  });

  protected readonly typeLabel = computed(() => (this.filter().type === 'INCOME' ? 'Gelir' : 'Gider'));

  // ---------- filtre değişiklikleri ----------

  protected setType(type: TransactionType): void {
    this.navigate({ type: type === 'EXPENSE' ? null : type });
  }

  protected setMonths(months: TrendMonths): void {
    this.navigate({ months: months === 12 ? null : months });
  }

  protected resetRange(): void {
    this.navigate({ startDate: null, endDate: null });
  }

  /** Varsayılan değerler URL'ye yazılmaz (null = parametreyi kaldır): kısa ve paylaşılabilir link. */
  private navigate(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], { queryParams, queryParamsHandling: 'merge' });
  }

  // ---------- dilime tıklayınca ilgili işlemler ----------

  private listPath(): string {
    return this.filter().type === 'INCOME' ? '/incomes' : '/expenses';
  }

  protected openCategory(categoryId: string): void {
    const { startDate, endDate } = this.filter();
    void this.router.navigate([this.listPath()], { queryParams: { categoryIds: categoryId, startDate, endDate } });
  }

  protected openPaymentMethod(method: string): void {
    if (method === NO_METHOD_KEY) {
      return;
    }
    const { startDate, endDate } = this.filter();
    void this.router.navigate([this.listPath()], { queryParams: { paymentMethod: method, startDate, endDate } });
  }
}
