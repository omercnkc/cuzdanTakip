import { Component, computed, input, output } from '@angular/core';
import { ChartComponent } from 'ng-apexcharts';
import { ChartPlaceholder } from './chart-placeholder';
import { ChartConfig, PieChartData } from './chart.models';
import {
  baseChart,
  chartStatus,
  formatMoney,
  formatPercent,
  isPieEmpty,
  sliceColors,
} from './chart-theme';

/**
 * Donut grafiği (kategori dağılımı, ödeme yöntemleri, abonelik payları). Ortada toplam; dilime tıklanınca o
 * dilimin anahtarı (kategori id, ödeme yöntemi kodu…) yayınlanır.
 *
 *   <app-donut-chart [data]="distribution()" [loading]="loading()" (sliceClick)="openCategory($event)" />
 */
@Component({
  selector: 'app-donut-chart',
  imports: [ChartComponent, ChartPlaceholder],
  template: `
    @let state = status();
    @if (state === 'ready') {
      <apx-chart [chart]="config().chart" [series]="config().series" [labels]="config().labels"
                 [colors]="config().colors" [legend]="config().legend" [dataLabels]="config().dataLabels"
                 [plotOptions]="config().plotOptions" [tooltip]="config().tooltip" [stroke]="config().stroke" />
    } @else {
      <app-chart-placeholder [status]="state" [height]="height()" [emptyTitle]="emptyTitle()"
                             [emptyDescription]="emptyDescription()" (retry)="retry.emit()" />
    }
  `,
  host: { class: 'd-block' },
})
export class DonutChart {
  readonly data = input<PieChartData | null | undefined>();
  readonly loading = input(false);
  /** Veri isteği hata verdi: grafik yerine "yüklenemedi" kutusu ve "Tekrar dene" düğmesi çıkar. */
  readonly failed = input(false);
  readonly retry = output<void>();
  readonly height = input(300);
  readonly totalLabel = input('Toplam');
  readonly emptyTitle = input('Bu dönemde veri yok');
  readonly emptyDescription = input<string>();
  readonly sliceClick = output<string>();

  protected readonly status = computed(() => chartStatus(this.loading(), isPieEmpty(this.data()), this.failed()));

  protected readonly config = computed<ChartConfig>(() => {
    const data = this.data() ?? { keys: [], labels: [], series: [], colors: [], total: 0 };
    return {
      chart: {
        ...baseChart('donut', this.height()),
        events: {
          dataPointSelection: (_event, _chart, options) => this.sliceClick.emit(data.keys[options?.dataPointIndex ?? 0]),
        },
      },
      series: data.series,
      labels: data.labels,
      colors: sliceColors(data.colors, data.series.length),
      legend: { position: 'bottom' },
      dataLabels: { enabled: true, formatter: (percent: number) => formatPercent(percent), dropShadow: { enabled: false } },
      stroke: { width: 2 },
      tooltip: { y: { formatter: (value: number) => formatMoney(value) } },
      plotOptions: {
        pie: {
          dataLabels: { minAngleToShowLabel: 15 },
          donut: {
            size: '66%',
            labels: {
              show: true,
              value: { formatter: (value: string) => formatMoney(Number(value)) },
              // Toplam backend'den: BigDecimal ile kuruşu kuruşuna toplanmış; tarayıcıda float toplamı yapılmaz.
              total: { show: true, label: this.totalLabel(), formatter: () => formatMoney(data.total) },
            },
          },
        },
      },
    };
  });
}
