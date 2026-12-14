import { Component, computed, Directive, input, output } from '@angular/core';
import { ChartComponent } from 'ng-apexcharts';
import { ChartPlaceholder } from './chart-placeholder';
import { ChartConfig, SeriesChartData } from './chart.models';
import {
  axisLabel,
  baseChart,
  chartStatus,
  formatCompactMoney,
  formatMoney,
  isSeriesEmpty,
  seriesColors,
  tooltipLabel,
} from './chart-theme';

/**
 * x/y eksenli grafikler: sütun (bar), çizgi (line), alan (area). Üçü aynı veriyi (SeriesChartData) ve aynı
 * girdileri alır; yalnızca ApexCharts ayarları farklıdır. Ortak kısım soyut AxisChartBase'te, her bileşen
 * kendi farkını `typeOptions()` ile ekler.
 *
 *   <app-bar-chart [data]="trend()" [loading]="loading()" />
 *   <app-bar-chart [data]="budgetVsActual()" horizontal />
 *   <app-area-chart [data]="daily()" [height]="240" />
 */

/** Üç bileşenin ortak şablonu (şablonlar kalıtımla geçmez; sabit olarak paylaşılır). */
const AXIS_CHART_TEMPLATE = `
  @let state = status();
  @if (state === 'ready') {
    <apx-chart [chart]="config().chart" [series]="$any(config().series)" [colors]="config().colors"
               [xaxis]="config().xaxis" [yaxis]="config().yaxis!" [legend]="config().legend"
               [dataLabels]="config().dataLabels" [plotOptions]="config().plotOptions" [tooltip]="config().tooltip"
               [stroke]="config().stroke" [fill]="config().fill" [grid]="config().grid" [markers]="config().markers" />
  } @else {
    <app-chart-placeholder [status]="state" [height]="height()" [emptyTitle]="emptyTitle()"
                           [emptyDescription]="emptyDescription()" (retry)="retry.emit()" />
  }
`;

@Directive({ host: { class: 'd-block' } })
abstract class AxisChartBase {
  readonly data = input<SeriesChartData | null | undefined>();
  readonly loading = input(false);
  /** Veri isteği hata verdi: grafik yerine "yüklenemedi" kutusu ve "Tekrar dene" düğmesi çıkar. */
  readonly failed = input(false);
  readonly retry = output<void>();
  readonly height = input(300);
  readonly emptyTitle = input('Bu dönemde veri yok');
  readonly emptyDescription = input<string>();
  /** money: "1,2 B ₺" ekseni ve "₺1.250,00" tooltip · count: düz tam sayı (ör. aylık kayıt sayısı, 7.6). */
  readonly valueFormat = input<'money' | 'count'>('money');

  protected readonly status = computed(() => chartStatus(this.loading(), isSeriesEmpty(this.data()), this.failed()));

  protected readonly config = computed<ChartConfig>(() => {
    const data = this.data() ?? { categories: [], series: [] };
    const count = this.valueFormat() === 'count';
    const base: ChartConfig = {
      chart: baseChart('line', this.height()),
      series: data.series,
      colors: seriesColors(data.series.map((s) => s.name)),
      xaxis: {
        categories: data.categories.map(axisLabel),
        labels: { rotate: 0, hideOverlappingLabels: true },
        axisBorder: { show: false },
        axisTicks: { show: false },
      },
      yaxis: count
        ? { labels: { formatter: (value: number) => formatCount(value) }, forceNiceScale: true, min: 0 }
        : { labels: { formatter: (value: number) => formatCompactMoney(value) } },
      legend: { show: data.series.length > 1, position: 'top', horizontalAlign: 'right' },
      dataLabels: { enabled: false },
      grid: { borderColor: '#e2e8f0', strokeDashArray: 4 },
      tooltip: {
        shared: true,
        intersect: false,
        // Eksende kısa etiket ("Oca 26"), tooltip'te uzun ("Ocak 2026"): ham anahtara indeksle ulaşılır.
        x: { formatter: (_value: number, opts?: { dataPointIndex: number }) =>
          tooltipLabel(data.categories[opts?.dataPointIndex ?? 0] ?? '') },
        y: { formatter: (value: number | null) => (count ? formatCount(value) : formatMoney(value)) },
      },
      plotOptions: {},
      stroke: {},
    };
    return this.typeOptions(base);
  });

  /** Grafik türüne özgü ayarlar; ortak ayarların üzerine yazar. */
  protected abstract typeOptions(base: ChartConfig): ChartConfig;
}

@Component({
  selector: 'app-bar-chart',
  imports: [ChartComponent, ChartPlaceholder],
  template: AXIS_CHART_TEMPLATE,
})
export class BarChart extends AxisChartBase {
  /** Yatay sütunlar (bütçe vs gerçekleşen: uzun kategori adları solda okunur). */
  readonly horizontal = input(false, { transform: (value: boolean | '') => value !== false });

  protected typeOptions(base: ChartConfig): ChartConfig {
    const horizontal = this.horizontal();
    return {
      ...base,
      chart: { ...base.chart, type: 'bar' },
      plotOptions: { bar: { horizontal, borderRadius: 4, columnWidth: '55%', barHeight: '60%' } },
      stroke: { show: true, width: 2, colors: ['transparent'] }, // sütunlar arasında boşluk
      // Yatayda değer ekseni x olur: ₺ biçimi x'e, y'de kategori adları kalır.
      ...(horizontal && {
        xaxis: { ...base.xaxis, labels: { ...base.xaxis!.labels, formatter: (value: string) => formatCompactMoney(+value) } },
        yaxis: { labels: { maxWidth: 140 } },
        grid: { ...base.grid, xaxis: { lines: { show: true } }, yaxis: { lines: { show: false } } },
      }),
    };
  }
}

@Component({
  selector: 'app-line-chart',
  imports: [ChartComponent, ChartPlaceholder],
  template: AXIS_CHART_TEMPLATE,
})
export class LineChart extends AxisChartBase {
  protected typeOptions(base: ChartConfig): ChartConfig {
    return {
      ...base,
      chart: { ...base.chart, type: 'line' },
      stroke: { curve: 'monotoneCubic', width: 3 },
      markers: { size: 3, strokeWidth: 0, hover: { size: 5 } },
    };
  }
}

@Component({
  selector: 'app-area-chart',
  imports: [ChartComponent, ChartPlaceholder],
  template: AXIS_CHART_TEMPLATE,
})
export class AreaChart extends AxisChartBase {
  protected typeOptions(base: ChartConfig): ChartConfig {
    return {
      ...base,
      chart: { ...base.chart, type: 'area' },
      stroke: { curve: 'monotoneCubic', width: 2 },
      fill: { type: 'gradient', gradient: { shadeIntensity: 1, opacityFrom: 0.45, opacityTo: 0.05, stops: [0, 90, 100] } },
    };
  }
}

const countFormat = new Intl.NumberFormat('tr-TR', { maximumFractionDigits: 0 });

/** Sayı ekseni: ApexCharts ara değerler (2,5) üretebilir; kişi sayısında yuvarlanır. */
function formatCount(value: number | null): string {
  return value === null ? '—' : countFormat.format(value);
}
