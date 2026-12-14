import { registerLocaleData } from '@angular/common';
import localeTr from '@angular/common/locales/tr';
import type { ApexChartEventOpts } from 'apexcharts';
import { Component, input, signal, Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ApexOptions, ChartComponent } from 'ng-apexcharts';
import { AreaChart, BarChart, LineChart } from './axis-charts';
import { PieChartData, SeriesChartData } from './chart.models';
import { DonutChart } from './donut-chart';

/** Gerçek <apx-chart> jsdom'da SVG çizemez; aynı seçicili bir taslak verilen ayarları saklar. */
@Component({ selector: 'apx-chart', template: '' })
class ApxChartStub {
  readonly chart = input<ApexOptions['chart']>();
  readonly series = input<ApexOptions['series']>();
  readonly labels = input<string[]>();
  readonly colors = input<string[]>();
  readonly legend = input<ApexOptions['legend']>();
  readonly dataLabels = input<ApexOptions['dataLabels']>();
  readonly plotOptions = input<ApexOptions['plotOptions']>();
  readonly tooltip = input<ApexOptions['tooltip']>();
  readonly stroke = input<ApexOptions['stroke']>();
  readonly xaxis = input<ApexOptions['xaxis']>();
  readonly yaxis = input<ApexOptions['yaxis']>();
  readonly fill = input<ApexOptions['fill']>();
  readonly grid = input<ApexOptions['grid']>();
  readonly markers = input<ApexOptions['markers']>();
}

function useStub(component: Type<unknown>): void {
  TestBed.overrideComponent(component, { remove: { imports: [ChartComponent] }, add: { imports: [ApxChartStub] } });
}

const PIE: PieChartData = {
  keys: ['4', '7'],
  labels: ['Market', 'Ulaşım'],
  series: [300.5, 99.5],
  colors: ['#F97316', '#0EA5E9'],
  total: 400,
};

const TREND: SeriesChartData = {
  categories: ['2026-11', '2026-12'],
  series: [
    { name: 'Gelir', data: [1000, 2000] },
    { name: 'Gider', data: [400, 0] },
  ],
};

registerLocaleData(localeTr); // uygulamada app.config.ts yapar; testler kendisi kaydeder

describe('DonutChart', () => {
  @Component({
    imports: [DonutChart],
    template: `<app-donut-chart [data]="data()" [loading]="loading()" [failed]="failed()"
                                (sliceClick)="clicked = $event" (retry)="retries = retries + 1" />`,
  })
  class Host {
    readonly data = signal<PieChartData | null>(null);
    readonly loading = signal(true);
    readonly failed = signal(false);
    clicked = '';
    retries = 0;
  }

  const setup = () => {
    useStub(DonutChart);
    const fixture = TestBed.createComponent(Host);
    fixture.detectChanges();
    const el = fixture.nativeElement as HTMLElement;
    const stub = () => fixture.debugElement.query((d) => d.componentInstance instanceof ApxChartStub)?.componentInstance as
      | ApxChartStub
      | undefined;
    return { fixture, el, host: fixture.componentInstance, stub };
  };

  it('yükleniyor → iskelet; boş → boş durum; veri → grafik', () => {
    const { fixture, el, host, stub } = setup();
    expect(el.querySelector('[role=status]')?.textContent).toContain('Grafik yükleniyor');
    expect(stub()).toBeUndefined();

    host.loading.set(false);
    host.data.set({ ...PIE, keys: [], labels: [], series: [], colors: [], total: 0 });
    fixture.detectChanges();
    expect(el.textContent).toContain('Bu dönemde veri yok');
    expect(stub()).toBeUndefined();

    host.data.set(PIE);
    fixture.detectChanges();
    expect(stub()!.series()).toEqual([300.5, 99.5]);
    expect(stub()!.labels()).toEqual(['Market', 'Ulaşım']);
    expect(stub()!.colors()).toEqual(['#F97316', '#0EA5E9']);
  });

  it('istek hata verdi → "Grafik yüklenemedi" kutusu; "Tekrar dene" (retry) yayınlar', () => {
    const { fixture, el, host, stub } = setup();
    host.loading.set(false);
    host.failed.set(true);
    fixture.detectChanges();

    const alert = el.querySelector('[role=alert]')!;
    expect(alert.textContent).toContain('Grafik yüklenemedi');
    expect(stub()).toBeUndefined();
    alert.querySelector('button')!.click();
    expect(host.retries).toBe(1);
  });

  it('ortadaki toplam backend toplamını ₺ ile yazar; dilime tıklamak anahtarı yayınlar', () => {
    const { fixture, host, stub } = setup();
    host.loading.set(false);
    host.data.set(PIE);
    fixture.detectChanges();

    const total = stub()!.plotOptions()!.pie!.donut!.labels!.total!;
    expect(total.label).toBe('Toplam');
    expect((total.formatter as () => string)()).toBe('400,00 ₺');

    const select = stub()!.chart()!.events!.dataPointSelection!;
    select(new MouseEvent('click'), {} as ApexCharts, { dataPointIndex: 1 } as ApexChartEventOpts);
    expect(host.clicked).toBe('7');
  });
});

describe('eksenli grafikler', () => {
  @Component({
    imports: [BarChart, LineChart, AreaChart],
    template: `
      @switch (kind) {
        @case ('bar') { <app-bar-chart [data]="data()" [horizontal]="horizontal" /> }
        @case ('line') { <app-line-chart [data]="data()" [valueFormat]="format" /> }
        @case ('area') { <app-area-chart [data]="data()" /> }
      }
    `,
  })
  class Host {
    kind: 'bar' | 'line' | 'area' = 'bar';
    horizontal = false;
    format: 'money' | 'count' = 'money';
    readonly data = signal<SeriesChartData | null>(TREND);
  }

  const render = (kind: Host['kind'], horizontal = false, data: SeriesChartData = TREND, format: Host['format'] = 'money') => {
    [BarChart, LineChart, AreaChart].forEach(useStub);
    const fixture = TestBed.createComponent(Host);
    Object.assign(fixture.componentInstance, { kind, horizontal, format });
    fixture.componentInstance.data.set(data);
    fixture.detectChanges();
    const stub = fixture.debugElement.query((d) => d.componentInstance instanceof ApxChartStub)?.componentInstance as
      | ApxChartStub
      | undefined;
    return { el: fixture.nativeElement as HTMLElement, stub };
  };

  it('sütun: Türkçe kısa ay etiketleri, anlam renkleri, ₺ y ekseni, uzun tooltip başlığı', () => {
    const { stub } = render('bar');
    expect(stub!.chart()!.type).toBe('bar');
    expect(stub!.xaxis()!.categories).toEqual(['Kas 26', 'Ara 26']);
    expect(stub!.colors()).toEqual(['#16a34a', '#dc2626']);

    const yFormat = (stub!.yaxis() as { labels: { formatter: (v: number) => string } }).labels.formatter;
    expect(yFormat(12500)).toBe('12,5 B ₺');

    const tooltip = stub!.tooltip()!;
    const xFormat = tooltip.x!.formatter as (v: number, o: { dataPointIndex: number }) => string;
    expect(xFormat(0, { dataPointIndex: 1 })).toBe('Aralık 2026');
    expect((tooltip.y as { formatter: (v: number | null) => string }).formatter(null)).toBe('—');
  });

  it('yatay sütun: ₺ biçimi x eksenine geçer', () => {
    const budget: SeriesChartData = {
      categories: ['Market', 'Ulaşım'],
      series: [{ name: 'Limit', data: [5000, 1000] }, { name: 'Gerçekleşen', data: [5200, 300] }],
    };
    const { stub } = render('bar', true, budget);
    expect(stub!.plotOptions()!.bar!.horizontal).toBe(true);
    expect(stub!.xaxis()!.categories).toEqual(['Market', 'Ulaşım']);
    expect((stub!.xaxis()!.labels!.formatter as (v: string) => string)('5000')).toBe('5 B ₺');
    expect(stub!.colors()).toEqual(['#94a3b8', '#4f46e5']);
  });

  it('çizgi ve alan: kendi türleri ve stilleri', () => {
    const line = render('line').stub!;
    expect(line.chart()!.type).toBe('line');
    expect(line.stroke()!.curve).toBe('monotoneCubic');

    TestBed.resetTestingModule();
    const area = render('area').stub!;
    expect(area.chart()!.type).toBe('area');
    expect(area.fill()!.type).toBe('gradient');
  });

  it('valueFormat=count: ₺ yerine düz sayı, eksen 0dan başlar (ör. aylık kayıt sayısı)', () => {
    const { stub } = render('line', false, { categories: ['2026-11', '2026-12'], series: [{ name: 'Yeni kayıt', data: [3, 1250] }] }, 'count');
    const yaxis = stub!.yaxis() as { min: number; labels: { formatter: (v: number) => string } };
    expect(yaxis.labels.formatter(1250)).toBe('1.250');
    expect(yaxis.labels.formatter(2.5)).toBe('3');
    expect(yaxis.min).toBe(0);
    expect((stub!.tooltip()!.y as { formatter: (v: number | null) => string }).formatter(1250)).toBe('1.250');
  });

  it('bütün değerler 0 ya da null ise boş durum', () => {
    const { el, stub } = render('area', false, {
      categories: ['2026-12-01', '2026-12-02'],
      series: [{ name: 'Gider', data: [0, null] }],
    });
    expect(stub).toBeUndefined();
    expect(el.textContent).toContain('Bu dönemde veri yok');
  });
});
