import { Component, computed, effect, inject, input } from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { BarChart, LineChart } from '../../../shared/charts/axis-charts';
import { DonutChart } from '../../../shared/charts/donut-chart';
import { DateRangePicker } from '../../../shared/components/date-range-picker/date-range-picker';
import { DateRange, dateRangeError } from '../../../shared/date/date-range';
import { DEFAULT_TREND_MONTHS, TREND_MONTHS, TrendMonths } from '../../reports/reports.models';
import { GroupDetailStore } from '../group-detail/group-detail.store';
import { DateRangeParams, GroupsService } from '../groups.service';
import { valueOrNothing } from '../../../shared/charts/chart-theme';
import { onChange } from '../../../shared/signals/on-change';

const ISO_DATE = /^\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\d|3[01])$/;

/** URL'deki aralık geçerliyse o, değilse grubun tüm geçmişi (backend aralıksız istekte tümünü döner). */
export function resolveGroupRange(startDate: string | undefined, endDate: string | undefined): DateRangeParams {
  const valid = !!startDate && !!endDate && ISO_DATE.test(startDate) && ISO_DATE.test(endDate)
    && dateRangeError({ start: startDate, end: endDate }) === null;
  return valid ? { startDate: startDate!, endDate: endDate! } : { startDate: null, endDate: null };
}

/**
 * Grup detayı › İstatistik sekmesi (5.18, plan §14.2 #11): kategori dağılımı (donut), üye katkısı (ödediği
 * vs payı, sütun) ve aylık trend (çizgi). Filtreler URL'de: ?startDate=&endDate= (ilk iki grafik; boşsa tüm
 * zamanlar) ve ?months=6|12|24 (trend). Dilime tıklayınca Harcamalar sekmesi o kategoriyle açılır.
 */
@Component({
  selector: 'app-stats-tab',
  imports: [ReactiveFormsModule, DateRangePicker, DonutChart, BarChart, LineChart],
  templateUrl: './stats-tab.html',
})
export class StatsTab {
  /** Hata veren kaynağı şablonda patlamadan okur (bkz. chart-theme.ts). */
  protected readonly valueOrNothing = valueOrNothing;

  private readonly store = inject(GroupDetailStore);
  private readonly groups = inject(GroupsService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  // URL query param'ları (withComponentInputBinding)
  readonly startDate = input<string>();
  readonly endDate = input<string>();
  readonly months = input<string>();

  protected readonly range = computed(() => resolveGroupRange(this.startDate(), this.endDate()), {
    equal: (a, b) => a.startDate === b.startDate && a.endDate === b.endDate,
  });
  protected readonly allTime = computed(() => this.range().startDate === null);
  protected readonly trendMonths = computed<TrendMonths>(
    () => TREND_MONTHS.find((m) => String(m) === this.months()) ?? DEFAULT_TREND_MONTHS,
  );
  protected readonly trendOptions = TREND_MONTHS;

  protected readonly rangeControl = new FormControl<DateRange>({ start: null, end: null }, { nonNullable: true });

  protected readonly distribution = rxResource({
    params: () => {
      const groupId = this.store.groupId();
      return groupId === null ? undefined : { groupId, range: this.range() };
    },
    stream: ({ params }) => this.groups.categoryDistribution(params.groupId, params.range),
  });
  protected readonly contribution = rxResource({
    params: () => {
      const groupId = this.store.groupId();
      return groupId === null ? undefined : { groupId, range: this.range() };
    },
    stream: ({ params }) => this.groups.memberContribution(params.groupId, params.range),
  });
  protected readonly trend = rxResource({
    params: () => {
      const groupId = this.store.groupId();
      return groupId === null ? undefined : { groupId, months: this.trendMonths() };
    },
    stream: ({ params }) => this.groups.monthlyTrend(params.groupId, params.months),
  });

  /** Üye sayısına göre yükseklik: üye başına ~56 px (iki yatay sütun), en az 260. */
  protected readonly contributionHeight = computed(() => {
    const count = this.contribution.hasValue() ? (this.contribution.value()?.categories.length ?? 0) : 0;
    return Math.max(260, count * 56 + 80);
  });

  constructor() {
    // Başka bir üye harcama ekleyip silince grafikler de değişir
    onChange(this.store.version, () => {
      this.distribution.reload();
      this.contribution.reload();
      this.trend.reload();
    });
    effect(() => {
      const { startDate, endDate } = this.range();
      this.rangeControl.setValue({ start: startDate, end: endDate }, { emitEvent: false });
    });
    // Yarım aralık yazılmaz: ikinci tarih seçilirken grafikler zıplamasın
    this.rangeControl.valueChanges.pipe(takeUntilDestroyed()).subscribe(({ start, end }) => {
      if (start && end) {
        this.navigate({ startDate: start, endDate: end });
      }
    });
  }

  protected setMonths(months: TrendMonths): void {
    this.navigate({ months: months === DEFAULT_TREND_MONTHS ? null : months });
  }

  protected showAllTime(): void {
    this.navigate({ startDate: null, endDate: null });
  }

  /** Dilim → Harcamalar sekmesi o kategori (ve seçili aralık) ile. */
  protected openCategory(category: string): void {
    const { startDate, endDate } = this.range();
    void this.router.navigate(['../expenses'], { relativeTo: this.route, queryParams: { category, startDate, endDate } });
  }

  private navigate(queryParams: Record<string, string | number | null>): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' });
  }
}
