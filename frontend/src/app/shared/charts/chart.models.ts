import { ApexOptions } from 'ng-apexcharts';

/**
 * budget-service rapor uçlarının yanıtları (PROJE_PLANI §8 "Dashboard ve raporlar"). Backend veriyi zaten
 * ApexCharts'ın beklediği biçimde döner; BigDecimal JSON'da sayı olarak gelir.
 */

/** Donut / pie: keys, labels, series ve colors aynı sırada (büyükten küçüğe). colors boşsa paletten seçilir. */
export interface PieChartData {
  keys: string[];
  labels: string[];
  series: number[];
  colors: string[];
  total: number;
}

/** Tek seri: data, categories ile aynı uzunlukta. null = henüz yaşanmamış gün (çizgi orada biter). */
export interface ChartSeries {
  name: string;
  data: (number | null)[];
}

/** Sütun / çizgi / alan: x ekseni değerleri ("2026-01", "2026-12-05" ya da kategori adı) ve seriler. */
export interface SeriesChartData {
  categories: string[];
  series: ChartSeries[];
}

/** Bir grafiğin ekrandaki hâli. */
export type ChartStatus = 'loading' | 'error' | 'empty' | 'ready';

/**
 * <apx-chart>'a verilen ayarlar. ApexOptions'ta her alan isteğe bağlıdır; burada kullandıklarımızı zorunlu
 * yaparak şablonda `!` yazmaktan kurtuluruz.
 */
export type ChartConfig = Required<
  Pick<ApexOptions, 'chart' | 'series' | 'colors' | 'dataLabels' | 'legend' | 'tooltip' | 'plotOptions' | 'stroke'>
> &
  Pick<ApexOptions, 'labels' | 'xaxis' | 'yaxis' | 'fill' | 'grid' | 'markers'>;
