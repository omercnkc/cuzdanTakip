import { registerLocaleData } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import localeTr from '@angular/common/locales/tr';
import { Component, input, LOCALE_ID } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { LineChart } from '../../../shared/charts/axis-charts';
import { SeriesChartData } from '../../../shared/charts/chart.models';
import { AdminDashboard as DashboardData } from '../admin.models';
import { AdminDashboard } from './admin-dashboard';

registerLocaleData(localeTr);

/** ApexCharts jsdom'da çizilemez: aynı seçicili taslak verilen girdileri saklar. */
@Component({ selector: 'app-line-chart', template: '' })
class LineChartStub {
  readonly data = input<SeriesChartData | null>();
  readonly loading = input(false);
  readonly valueFormat = input<string>();
  readonly height = input<number>();
  readonly emptyTitle = input<string>();
}

const full: DashboardData = {
  users: { total: 1250, active: 1200, banned: 30, newThisMonth: 42 },
  budget: { totalTransactions: 98000, activeSubscriptions: 310, monthlyTransactions: 4100 },
  groups: { total: 80, active: 64, totalExpenses: 2300 },
};

describe('AdminDashboard', () => {
  let fixture: ComponentFixture<AdminDashboard>;
  let http: HttpTestingController;
  const el = () => fixture.nativeElement as HTMLElement;
  const text = (testId: string) => el().querySelector(`[data-testid="${testId}"]`)?.textContent?.trim();
  const chart = () => fixture.debugElement.query((d) => d.componentInstance instanceof LineChartStub).componentInstance as LineChartStub;
  const settle = async () => {
    await new Promise((resolve) => setTimeout(resolve, 0));
    fixture.detectChanges();
  };
  const open = async (data: DashboardData = full) => {
    fixture = TestBed.createComponent(AdminDashboard);
    fixture.detectChanges();
    await settle();
    http.expectOne('/api/admin/dashboard').flush(data);
    const reg = http.expectOne((r) => r.url === '/api/admin/users/registrations');
    reg.flush([{ month: '2026-11', count: 5 }, { month: '2026-12', count: 7 }]);
    await settle();
    return reg.request.params;
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: LOCALE_ID, useValue: 'tr-TR' }],
    });
    TestBed.overrideComponent(AdminDashboard, { remove: { imports: [LineChart] }, add: { imports: [LineChartStub] } });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('dört ana kart ve ikincil sayılar Türkçe biçimde; grafik son 12 ayın kayıtlarını sayı biçiminde çizer', async () => {
    const params = await open();

    expect(params.get('months')).toBe('12');
    expect(text('kpi-users')).toBe('1.250');
    expect(text('kpi-new')).toBe('42');
    expect(text('kpi-groups')).toBe('64');
    expect(text('kpi-transactions')).toBe('98.000');
    expect(text('kpi-banned')).toBe('30');
    expect(text('kpi-subs')).toBe('310');
    expect(el().querySelector('[data-testid^="hint-"]')).toBeNull();

    expect(chart().valueFormat()).toBe('count');
    expect(chart().data()).toEqual({ categories: ['2026-11', '2026-12'], series: [{ name: 'Yeni kayıt', data: [5, 7] }] });
    expect(text('period-total')).toContain('son 12 ayda 12');
  });

  it('budget/group servisi kapalıysa (null alanlar) kart "—" ve açıklama gösterir, kullanıcı sayıları yine gelir', async () => {
    await open({
      ...full,
      budget: { totalTransactions: null, activeSubscriptions: null, monthlyTransactions: null },
      groups: { total: null, active: null, totalExpenses: null },
    });

    expect(text('kpi-users')).toBe('1.250');
    expect(text('kpi-transactions')).toBe('—');
    expect(text('hint-transactions')).toContain('Bütçe servisine ulaşılamadı');
    expect(text('kpi-groups')).toBe('—');
    expect(text('hint-groups')).toContain('Grup servisine ulaşılamadı');
    expect(text('kpi-subs')).toBe('—');
  });

  it('dönem düğmesi grafiği yeniden ister', async () => {
    await open();
    const btn = [...el().querySelectorAll<HTMLButtonElement>('.range-btn')].find((b) => b.textContent!.includes('24'))!;
    btn.click();
    await settle();

    const req = http.expectOne((r) => r.url === '/api/admin/users/registrations');
    expect(req.request.params.get('months')).toBe('24');
    req.flush([]);
    await settle();
    expect(btn.getAttribute('aria-pressed')).toBe('true');
  });

  it('özet yüklenemezse hata ve tekrar dene', async () => {
    fixture = TestBed.createComponent(AdminDashboard);
    fixture.detectChanges();
    await settle();
    http.expectOne('/api/admin/dashboard').flush({}, { status: 500, statusText: 'err' });
    http.expectOne((r) => r.url === '/api/admin/users/registrations').flush([]);
    await settle();
    expect(el().querySelector('.alert-danger')!.textContent).toContain('Özet yüklenemedi');

    el().querySelector<HTMLButtonElement>('.alert-danger button')!.click();
    await settle();
    http.expectOne('/api/admin/dashboard').flush(full);
    await settle();
    expect(text('kpi-users')).toBe('1.250');
  });
});
